package tara.nodes.spouts;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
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
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriBuilderException;
import tara.TaraConfig;
import tara.TaraLog;
import tara.TaraWebErrorHandler;
import tara.nodes.bolts.NodeType;
import tara.nodes.bolts.Observer;
import tara.types.tuples.GCTuple;

public class GCSource extends ProviderSpout {
	private static final long serialVersionUID = -4447273892586304328L;
	
	private static GCSource instance;
	
	private Queue<GCTuple> queue;
	private GCTuple output;
	private Observer gc;

	private WebTarget[] sources;
	
	public GCSource() {
		// Initialization done in open()
	}
	
	@Override
	public NodeType type() { return NodeType.GC_SOURCE; }
	
	@Override
	public void open(Map<String, Object> conf, TopologyContext context, SpoutOutputCollector collector) {
		super.open(conf, context, collector);
		
		// Initialize state
		this.queue = new ConcurrentLinkedQueue<GCTuple>();
		this.output = new GCTuple(id, 0, null);
		this.gc = new Observer(TaraConfig.EXECUTORS);
		
		// Start web service for sinks
		// Store this GCSource to be this JVMs instance
		GCSource.instance = this;
		URI uri = null;
		try {
			uri = UriBuilder.fromUri("http://" + InetAddress.getLocalHost().getHostAddress())
							.port(TaraConfig.GC_SOURCE_BASE_PORT+ this.id.id).build();
		} catch (IllegalArgumentException | UriBuilderException | UnknownHostException e) {
			TaraLog.error(this, "Could not start GCSource web service!");
			e.printStackTrace();
			System.exit(1);
		}
		ResourceConfig config = new ResourceConfig(GCSourceWebService.class);
		config.register(TaraWebErrorHandler.class);
		config.register(JacksonFeature.class);
		GrizzlyHttpServerFactory.createHttpServer(uri, config);
		
		// Connect to other GCSources
		this.sources = new WebTarget[TaraConfig.GC_SOURCES];
		for (int i=0; i<TaraConfig.GC_SOURCES; i++) {
			if (i != id.id) sources[i] = connectSource(i);
		}
		
		// Start thread to periodically emit progress to other GCSources
		new Thread(() -> {
			while(true) {
				periodically();
				try { Thread.sleep(TaraConfig.OBSERVER_POLL); } catch (InterruptedException e) {}
			}
		}).start();
	}

	@Override
	protected Values generateNextTuple() {
		GCTuple gt;
		synchronized (queue) {
			if (queue.isEmpty()) return null;
			gt = queue.poll();
		}
		// Update state
		TaraLog.info(this, "Received new gc tuple " + gt);
		Set<Integer> es;
		if (gt.creator.type == NodeType.GC_SOURCE) {
			if (gt.cnr <= gc.current) return null;
			gc.current = gt.cnr;
			es = gt.executors;
		} else {
			if (!gc.update(gt.creator.id, gt.cnr)) return null;
			es = new HashSet<>();
			for (int i=0; i<TaraConfig.EXECUTORS; i++) {
				if (gc.thresholds.get(i) >= gc.current) es.add(i);
			}
		}
		
		// Publish new gc threshold
		this.output = new GCTuple(id, gc.current, es);
		TaraLog.info(this, "Publish new gc tuple " + this.output);
		return new Values(this.output);
	}

	@Override
	protected Object generateMsgId(Object value) {
		return ((GCTuple) value).cnr;
	}

	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		declarer.declare(new Fields("tuple"));
	}
	
	public void periodically() {
		for (int i=0; i<sources.length; i++) {
			try {
				sources[i].request().post(Entity.json(output)).close();
			} catch (Exception e) {
				// Try to reestablish connection
				sources[i] = connectSource(i);
			}
		}
	}
	
	private WebTarget connectSource(int id) {
		String server = TaraConfig.getServer("gcSource", id);
		URI uri = UriBuilder.fromUri("http://" + server).port(TaraConfig.GC_SOURCE_BASE_PORT + id).build();
		return ClientBuilder.newClient().register(JacksonFeature.class).target(uri).path("/source");
	}
	
	public void receiveGCTuple(GCTuple gc) {
		this.queue.add(gc);
	}
	
	// Web service for receiving values from GCSinks
	@Singleton
	@Path("/source")
	public static class GCSourceWebService {
		private GCSource source;
		
		public GCSourceWebService() {
			this.source = GCSource.instance;
		}
		
		@POST
		@Consumes("application/json")
		public void receive(GCTuple gc) {
			source.receiveGCTuple(gc);
		}
	}
}
