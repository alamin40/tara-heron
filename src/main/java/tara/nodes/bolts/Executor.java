package tara.nodes.bolts;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

import org.apache.heron.api.bolt.OutputCollector;
import org.apache.heron.api.topology.OutputFieldsDeclarer;
import org.apache.heron.api.topology.TopologyContext;
import org.apache.heron.api.tuple.Fields;
import org.apache.heron.api.tuple.Tuple;
import org.apache.heron.api.tuple.Values;
import org.glassfish.jersey.grizzly2.httpserver.GrizzlyHttpServerFactory;
import org.glassfish.jersey.jackson.JacksonFeature;
import org.glassfish.jersey.server.ResourceConfig;

import jakarta.inject.Singleton;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriBuilderException;
import tara.TaraConfig;
import tara.TaraLog;
import tara.TaraWebErrorHandler;
import tara.types.Application;
import tara.types.Payload;
import tara.types.Request;
import tara.types.Snapshot;
import tara.types.Window;
import tara.types.WindowOpinions;
import tara.types.tuples.BaseTuple;
import tara.types.tuples.ConsensusTuple;
import tara.types.tuples.GCTuple;
import tara.types.tuples.ProgressTuple;
import tara.types.tuples.TupleType;
import tara.types.tuples.ViewTuple;

public class Executor extends ProviderBolt {
	private static final long serialVersionUID = -1856513196348396674L;

	public static Executor instance;

	// State
	private Application app;
	private int next;
	private ExecutorPartition[] partitions;
	private Map<Integer, Integer> filter;
	private Map<Integer, Payload> results;
	private int checkpoint;
	private Observer gc;

	// Store snapshots in RAM for now
	public Map<Integer, Snapshot> snapshots;
	private transient WebTarget[] snapshotWS;
	
	// Send result back to request sources
	private transient ArrayList<LinkedBlockingQueue<List<Payload>>> resultQueues;

	
	@Override
	public NodeType type() { return NodeType.EXECUTOR; }
	
	public Executor(Application app) {
		this.app = app;
	}

	@Override
	public void prepare(Map<String, Object> heronConf, TopologyContext context, OutputCollector collector) {
		super.prepare(heronConf, context, collector);
		
		// Initialize state
		this.app.init();
		this.next = 0;
		this.partitions = new ExecutorPartition[TaraConfig.PARTITIONS];
		for (int i=0; i < TaraConfig.PARTITIONS; i++) {
			this.partitions[i] = new ExecutorPartition();
		}
		this.filter = new HashMap<Integer, Integer>();
		this.results = new HashMap<Integer, Payload>();
		this.checkpoint = 0;
		this.gc = new Observer(TaraConfig.GC_SOURCES);
		this.snapshots = new ConcurrentHashMap<Integer, Snapshot>();
		
		// Start threads to send results to result sinks
		this.resultQueues = new ArrayList<LinkedBlockingQueue<List<Payload>>>(TaraConfig.PARTITIONS);
		for (int i=0; i < TaraConfig.PARTITIONS; i++) {
			this.resultQueues.add(new LinkedBlockingQueue<>(100));
			new Thread(new ExecutorResultQueue(i)).start();
		}
		
		// Start snapshot web service
		Executor.instance = this;
		URI uri = null;
		try {
			uri = UriBuilder.fromUri("http://" + InetAddress.getLocalHost().getHostAddress())
							.port(TaraConfig.EXECUTOR_SNAPSHOT_BASE_PORT + this.id.id).build();
		} catch (IllegalArgumentException | UriBuilderException | UnknownHostException e) {
			TaraLog.error(this, "Could not start Executor snapshot web service!");
			e.printStackTrace();
			System.exit(1);
		}
		ResourceConfig config = new ResourceConfig(SnapshotWebService.class);
		config.register(JacksonFeature.class);
		config.register(TaraWebErrorHandler.class);
		GrizzlyHttpServerFactory.createHttpServer(uri, config);
		
		// Connect to other executors snapshot web service
		this.snapshotWS = new WebTarget[TaraConfig.EXECUTORS];
		for (int i=0; i < TaraConfig.EXECUTORS; i++) {
			if (i != id.id) this.snapshotWS[i] = connectExecutorSnapshotSource(i);
		}
		
		// Start Thread to periodically emit progress to Controllers
		new Thread(() -> {
			while(true) {
				periodically();
				try { Thread.sleep(TaraConfig.OBSERVER_POLL); } catch (InterruptedException e) {}
			}
		}).start();
	}
	
	private WebTarget connectResultSinkSource(int id) {
		String server = TaraConfig.getServer("requestSource", id);
		URI uri = UriBuilder.fromUri("http://" + server).port(TaraConfig.RESULT_SINK_BASE_PORT + id).build();
		System.out.println("Connect to resultsinks on " + uri);
		return ClientBuilder.newClient().register(JacksonFeature.class).target(uri).path("/resultQueue");
	}
	
	private WebTarget connectExecutorSnapshotSource(int id) {
		String server = TaraConfig.getServer("executor", id);
		URI uri = UriBuilder.fromUri("http://" + server).port(TaraConfig.EXECUTOR_SNAPSHOT_BASE_PORT + id).build();
		return ClientBuilder.newClient().register(JacksonFeature.class).target(uri).path("/snapshot");
	}
	
	@Override
	public void execute(Tuple input) {
		TaraLog.info(this, "Received tuple: " + input + " from " + input.getSourceComponent() + " " + input.getSourceTask());
		BaseTuple tuple = (BaseTuple) input.getValue(0);
		// Receive different tuples from different sources
		switch (tuple.creator.type) {
		case COMMITTER:
			// Executors never ack consensus tuples
			processConsensus((ConsensusTuple) tuple);
			break;
		case GC_SOURCE:
			processGC((GCTuple) tuple);
			if(TaraConfig.ALO) synchronized (collector) { collector.ack(input); }
			break;
		case VIEW_SOURCE:
			processView((ViewTuple) tuple);
			if(TaraConfig.ALO) synchronized (collector) { collector.ack(input); }
			break;
		default:
			TaraLog.warning(this, "Tuple from unexpected source in Executor " + input);
			break;
		}
	}

	private void processConsensus(ConsensusTuple ct) {
		// Process tuple
		if (!partitions[ct.partition].command(ct)) return;
		
		// Process commands
		while (true) {
			// Get command
			ExecutorPartition p = partitions[next % TaraConfig.PARTITIONS];
			ExecutorPartition.PayloadList cmds = p.commands.get(next / TaraConfig.PARTITIONS);
			if (cmds == null) break;
			// Not a NOOP, execute commands
			if (!cmds.noop) {
				List<Payload> send = new LinkedList<>();
				for (Payload x : cmds.cmds) {
					TaraLog.info(this, "Command for next partition " + next % TaraConfig.PARTITIONS + ": " + x);
					// Execute command if necessary
					if (filter.get(x.cid) == null) filter.put(x.cid, 0);
					if (filter.get(x.cid) <= x.xnr) {
						byte[] a = app.execute(x);
						Payload r = new Payload(x.cid, x.xnr, a);
						results.put(x.cid, r);
						filter.put(x.cid, x.xnr + 1);
					}
					
					// Publish result if available; Executors act directly as result sink
					if (this.results.get(x.cid).xnr == x.xnr) {
						Payload result = results.get(x.cid);
						send.add(result);
					}
				}
				// Send results to result sinks; block if queue is full
				LinkedBlockingQueue<List<Payload>> queue = resultQueues.get(next % TaraConfig.PARTITIONS);
				try {
					queue.put(send);
				} catch (InterruptedException e) {
					TaraLog.error(this, "Could not add result " + next + " to result queue!");
					e.printStackTrace();
				}
			}
			
			// Create snapshot if necessary
			next++;
			int c = next / TaraConfig.CHECKPOINT_INTERVAL;
			if (checkpoint < c) {
				TaraLog.info(this, "Create snapshot for " + c);
				// Create and store snapshot
				Snapshot snapshot = new Snapshot(app.getState(), filter, this.results);
				storeSnapshot(snapshot, c);
				checkpoint = c;
				
				// Publish new checkpoint
				GCTuple checkpoint = new GCTuple(id, c, null);
				synchronized(collector) {
					collector.emit(new Values(checkpoint, 0, TupleType.GC));
				}
			}
		}
	}
	
	private void processGC(GCTuple gt) {
		// Process tuple
		if (!gc.update(gt.creator.id, gt.cnr * TaraConfig.CHECKPOINT_INTERVAL)) return;
		
		// Load snapshot if necessary
		int cnr = gc.current / TaraConfig.CHECKPOINT_INTERVAL;
		if (next < gc.current) {
			// Get snapshot
			Snapshot snapshot = getSnapshot(cnr);
			if (snapshot == null) return;
			
			// Update state
			app.applySate(snapshot.state);
			next = cnr * TaraConfig.CHECKPOINT_INTERVAL;
			for (int i=0; i < TaraConfig.PARTITIONS; i++) {
				partitions[i].gc(next / TaraConfig.PARTITIONS);
			}
			filter = snapshot.filter;
			results = snapshot.results;
			checkpoint = cnr;
			storeSnapshot(snapshot, cnr);
		} else {
			// Move windows
			for (int i=0; i < TaraConfig.PARTITIONS; i++) {
				partitions[i].gc(gc.current / TaraConfig.PARTITIONS);
			}
		}
		
		// Discard old snapshots
		deleteOldSnapshots(cnr);
	}
	
	private void storeSnapshot(Snapshot s, int cnr) {
		snapshots.put(cnr, s);
	}
	
	private void deleteOldSnapshots(int cnr) {
		snapshots.keySet().removeIf((k) -> k < cnr);
	}
	
	private Snapshot getSnapshot(int cnr) {
		for (int i=0; i < TaraConfig.EXECUTORS; i++) {
			if (i != id.id) {
				try {
					Response r = snapshotWS[i].path("" + cnr).request().get();
					if (Status.fromStatusCode(r.getStatus()) == Status.OK) {
						Snapshot s = r.readEntity(Snapshot.class);
						r.close();
						return s;
					} else {
						r.close();
					}
				} catch (Exception e) {
					e.printStackTrace();
					// Try to reestablish connection
					snapshotWS[i] = connectExecutorSnapshotSource(i);
				}
			}
		}
		return null;
	}
	
	private void processView(ViewTuple vt) {
		partitions[vt.partition].view(vt);
	}
	
	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		declarer.declare(new Fields("tuple", "partition", "type"));
	}

	private void periodically() {
		for (int i=0; i < TaraConfig.PARTITIONS; i++) {
			ProgressTuple progress = new ProgressTuple(id, partitions[i].progressActual);
			synchronized(collector) {
				collector.emit(new Values(progress, i, TupleType.PROGRESS));
			}
		}
	}

	private class ExecutorPartition {
		// State
		private WindowOpinions<Request> commits;
		private Window<PayloadList> commands;
		private int[] progress;
		// Keeps track of only actual requests (no NOOPs)
		private int[] progressActual;
		private Observer view;
		
		public ExecutorPartition() {
			this.commits = new WindowOpinions<>(TaraConfig.COMMITTERS, 0, TaraConfig.WINDOW_SIZE);
			this.commands = new Window<>(0, TaraConfig.WINDOW_SIZE);
			this.progress = new int[TaraConfig.REQUEST_SOURCES];
			this.progressActual = new int[TaraConfig.REQUEST_SOURCES];
			this.view = new Observer(TaraConfig.VIEW_SOURCES);
		}
		
		// Request handling
		public boolean command(ConsensusTuple ct) {
			// Check tuple
			if (ct.view != view.current) return false;
			if (!commits.get(ct.creator.id).appendable(ct.snr)) return false;
			
			// Update state
			commits.get(ct.creator.id).append(ct.request);
			if (commits.available(ct.snr) < TaraConfig.F+1) return false;
			
			// Consensus process is complete
			commits.fill(ct.snr);
			TaraLog.info(this, "Consensus for command " + ct);
			// Check for NOOP signal and use correct value accordingly
			PayloadList list = (ct.request.noop ? new PayloadList() : new PayloadList(ct.request.cmd));
			commands.put(ct.snr, list);
			progress[ct.request.source] = ct.request.rnr + 1;
			if (!ct.request.noop) progressActual[ct.request.source] = ct.request.rnr + 1;
			return true;
		}
		
		// Garbage collection
		public void gc(int s) {
			commits.move(s);
			commands.move(s);
		}
		
		// View change
		public void view(ViewTuple vt) {
			// Update view state
			if (!view.update(vt.creator.id, vt.view)) return;
			
			// Handle view change
			commits.sync(commands.pos());
		}
		
		// This special class is used to signal NOOPs outside of requests
		public class PayloadList {
			public boolean noop;
			public List<Payload> cmds;
			
			public PayloadList(List<Payload> cmds) {
				this.cmds = cmds;
				this.noop = false;
			}
			
			public PayloadList() {
				this.noop = true;
			}
		}
	}
	
	private class ExecutorResultQueue implements Runnable {
		private int partition;

		public ExecutorResultQueue(int partition) {
			this.partition = partition;
		}

		@Override
		public void run() {
			// Initialize data
			LinkedBlockingQueue<List<Payload>> queue = resultQueues.get(partition);
			WebTarget[] targets = new WebTarget[TaraConfig.REQUEST_SOURCES/TaraConfig.PARTITIONS];
			for (int i=0; i < targets.length; i++) {
				System.out.println("Connect to " + ((i * TaraConfig.PARTITIONS) + partition));
				targets[i] = connectResultSinkSource((i * TaraConfig.PARTITIONS) + partition);
			}
			List<Payload> results = new LinkedList<Payload>();
			// Main loop
			while (true) {
				try {
					results.addAll(queue.take());
				} catch (InterruptedException e2) {
					continue;
				}
				List<Payload> p;
				while ((p = queue.poll()) != null) {
					results.addAll(p);
				}
				TaraLog.info(this, "Send result to result queues: " + results.size());
				for (int i = 0; i < targets.length; i++) {
					try {
						targets[i].request().post(Entity.json(results)).close();
					} catch (Exception e) {
						e.printStackTrace();
						// Try to reestablish connection
						targets[i] = connectResultSinkSource((i * TaraConfig.PARTITIONS) + partition);
					}
				}
				results.clear();
			}
		}
	}
	
	// Snapshot Web Service
	@Singleton
	@Path("/snapshot")
	public static class SnapshotWebService {
		private Executor executor;
		
		public SnapshotWebService() {
			this.executor = Executor.instance;
		}
		
		@GET
		@Path("{cnr}")
		@Produces("application/json")
		public Response get(@PathParam("cnr") int cnr) {
			Snapshot s = executor.snapshots.get(cnr);
			return (s != null) ? Response.ok(s).build() : Response.noContent().build();
		}
	}
}
