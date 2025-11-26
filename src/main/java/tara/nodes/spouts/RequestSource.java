package tara.nodes.spouts;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.apache.heron.api.spout.SpoutOutputCollector;
import org.apache.heron.api.topology.OutputFieldsDeclarer;
import org.apache.heron.api.topology.TopologyContext;
import org.apache.heron.api.tuple.Fields;
import org.apache.heron.api.tuple.Values;
import org.glassfish.jersey.grizzly2.httpserver.GrizzlyHttpServerFactory;
import org.glassfish.jersey.jackson.JacksonFeature;
import org.glassfish.jersey.server.ResourceConfig;

import jakarta.inject.Singleton;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriBuilderException;
import tara.TaraConfig;
import tara.TaraLog;
import tara.TaraWebErrorHandler;
import tara.nodes.bolts.NodeType;
import tara.types.Payload;
import tara.types.Request;
import tara.types.tuples.ProgressTuple;
import tara.types.tuples.RequestTuple;
import tara.types.tuples.TupleType;

public class RequestSource extends ProviderSpout {
	private static final long serialVersionUID = -4093565447903529627L;

	public static RequestSource instance;

	// State
	private int partition;
	private Queue<Payload> commands;
	private int next;
	// Keeps track of only actual requests (no NOOPs)
	private int nextActual;
	
	public RequestSource() { /* Initialization done in open() */ }
	
	@Override
	public NodeType type() { return NodeType.REQUEST_SOURCE; }

	@Override
	public void open(Map<String, Object> conf, TopologyContext context, SpoutOutputCollector collector) {
		super.open(conf, context, collector);
		
		// Initialize state
		this.partition = TaraConfig.getPartition(this.id.id);
		this.commands = new ConcurrentLinkedQueue<Payload>();
		this.next = 0;
		this.nextActual = 0;
		this.batch = new LinkedList<>();
		
		this.clients = new HashMap<>();
		this.resultFilter = new HashMap<>();
		
		// Start result web service
		// Store this RequestSource to be this JVMs instance
		RequestSource.instance = this;
		URI uri = null;
		try {
			uri = UriBuilder.fromUri("http://" + InetAddress.getLocalHost().getHostAddress())
							.port(TaraConfig.RESULT_SINK_BASE_PORT + this.id.id).build();
		} catch (IllegalArgumentException | UriBuilderException | UnknownHostException e) {
			TaraLog.error(this, "Could not start Frontend web service!");
			e.printStackTrace();
			System.exit(1);
		}
		ResourceConfig config = new ResourceConfig(ResultQueue.class);
		config.register(TaraWebErrorHandler.class);
		config.register(JacksonFeature.class);
		GrizzlyHttpServerFactory.createHttpServer(uri, config);

		// Publish location in registry
		TaraConfig.publishRequestSourceLocation(this.id.id);
		
		// Setup listen sockets for incoming client connections
		new Thread(() -> {
			int port = TaraConfig.REQUEST_SOURCE_CLIENT_PORT + this.id.id;
			try (ServerSocket ss = new ServerSocket(port)) {
				TaraLog.info(this, "Listening on: " + ss.getLocalPort());

				while (true) {
					Socket s = ss.accept();
					s.setTcpNoDelay(true);
					TaraLog.info(this, "New connection!");
					new Thread(() -> clientLoop(s)).start();
				}
			} catch (IOException e) {
				TaraLog.error(this, "Error in server socket: " + e);
				e.printStackTrace();
			}
		}).start();
		
		// Start thread to periodically emit progress to Controllers
		new Thread(() -> {
			while(true) {
				periodically();
				try { Thread.sleep(TaraConfig.OBSERVER_POLL); } catch (InterruptedException e) {}
			}
		}).start();
	}
	
	private void clientLoop(Socket s) {
		try {
			DataOutputStream dos = new DataOutputStream(s.getOutputStream());
			DataInputStream dis = new DataInputStream(s.getInputStream());

			// Read first command from client (and populate data structs)
			Payload c = Payload.readDataStream(dis);
			this.commands.add(c);
			this.clients.put(c.getClientId(), dos);
			
			// Command loop
			while (true) {
				c = Payload.readDataStream(dis);
				this.commands.add(c);
			}
		} catch (IOException e) {
			TaraLog.warning(this, "Error in client socket: " + e.getMessage() + "! Closing connection.");
		} finally {
			try {
				s.close();
			} catch (IOException e) {
				// Do nothing in cleanup
			}
		}
	}

	@Override
	protected Object generateMsgId(Object value) {
		// Do not use retransmission for request source as this strongly reduces the performance when a proposer fails.
		return null;
	}
	
	private long batchTimeout;
	private List<Payload> batch;
	
	@Override
	protected Values generateNextTuple() {
		// Check whether to force send either the existing batch or a NOOP
		boolean force = System.currentTimeMillis() > batchTimeout;

		if (!force && commands.isEmpty()) return null;
		while (batch.size() < TaraConfig.BATCH_SIZE) {
			Payload c = commands.poll();;
			if (c == null) break;
			batch.add(c);
		}
		if (batch.size() < TaraConfig.BATCH_SIZE && !force) {
			return null;
		}
		// If the batch is empty, we want to send a NOOP
		Request r;
		boolean actualRequest;
		if (batch.size() == 0) {
			r = new Request(this.id.id, next);
			actualRequest = false;
		} else {
			r = new Request(this.id.id, next, batch);
			actualRequest = true;
			
			// Clear the batch
			batch = new LinkedList<>();
		}
		// Update state
		next++;
		if (actualRequest) nextActual = next;
		batchTimeout = System.currentTimeMillis() + TaraConfig.BATCH_TIMEOUT;
		
		RequestTuple request = new RequestTuple(this.id, r);
		TaraLog.info(this, "Emitting new request " + request);
		return new Values(request, partition, TupleType.REQUEST);
	}

	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		declarer.declare(new Fields("tuple", "partition", "type"));
	}
	
	public void periodically() {
		ProgressTuple progress = new ProgressTuple(id, nextActual);
		synchronized (collector) {
			collector.emit(new Values(progress, partition, TupleType.PROGRESS));
		}
	}
	
	/***************
	 * Result Sink
	 ***************/
	private HashMap<Integer, DataOutputStream> clients;
	private HashMap<Integer, Integer> resultFilter;
	
	public void sendResult(List<Payload> res) {
		for (Payload p : res) {
			DataOutputStream dos = this.clients.get(p.cid);
			if (dos != null) {
				// Already sent this result to the client
				if (resultFilter.get(p.cid) != null && resultFilter.get(p.cid) >= p.xnr) continue;
				try {
					TaraLog.info(this, "Relaying result " + p + " to client " + p.cid);
					synchronized(dos) {
						Payload.writeDataStream(dos, p);
					}
					resultFilter.put(p.cid, p.xnr);
				} catch (IOException e) {
					TaraLog.warning(this, "Failed to send reply to client " + p.cid + ": " + e);
				}
			}
		}
	}
	
	// WebService for relaying Requests to Client
	@Singleton
	@Path("/resultQueue")
	public static class ResultQueue {
		private RequestSource source;
		
		public ResultQueue() {			
			this.source = RequestSource.instance;
		}

		@POST
		@Consumes("application/json")
		public void receiveReply(List<Payload> res) {
			TaraLog.info(this, "Received result " + res);
			source.sendResult(res);
		}
	}
}
