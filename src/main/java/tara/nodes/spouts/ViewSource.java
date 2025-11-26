package tara.nodes.spouts;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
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
import tara.types.tuples.ViewTuple;

public class ViewSource extends ProviderSpout {
	private static final long serialVersionUID = -2752586948690123687L;

	private static ViewSource instance;
	
	private int partition;
	private ViewTuple output;
	private Queue<ViewTuple> queue;
	private Observer view;
	
	private WebTarget[] sources;
	
	public ViewSource() {
		// Initialization done in open()
	}
	
	@Override
	public NodeType type() { return NodeType.VIEW_SOURCE; }

	@Override
	public void open(Map<String, Object> conf, TopologyContext context, SpoutOutputCollector collector) {
		super.open(conf, context, collector);
		
		// Initialize state
		this.partition = TaraConfig.getPartition(this.id.id);
		this.output = new ViewTuple(id, partition, 0);
		this.queue = new ConcurrentLinkedQueue<ViewTuple>();
		this.view = new Observer(TaraConfig.CONTROLLERS);
		
		// Start web service for sinks
		// Store this ViewSource to be this JVMs instance
		ViewSource.instance = this;
		URI uri = null;
		try {
			uri = UriBuilder.fromUri("http://" + InetAddress.getLocalHost().getHostAddress())
							.port(TaraConfig.VIEW_SOURCE_BASE_PORT +  this.id.id).build();
		} catch (IllegalArgumentException | UriBuilderException | UnknownHostException e) {
			TaraLog.error(this, "Could not start ViewSource web service!");
			e.printStackTrace();
			System.exit(1);
		}
		ResourceConfig config = new ResourceConfig(ViewSourceWebService.class);
		config.register(TaraWebErrorHandler.class);
		config.register(JacksonFeature.class);
		GrizzlyHttpServerFactory.createHttpServer(uri, config);

		// Connect to other ViewSources
		this.sources = new WebTarget[TaraConfig.VIEW_SOURCES];
		for (int i=0; i<TaraConfig.VIEW_SOURCES; i++) {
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
		ViewTuple vt;
		synchronized (queue) {
			if (queue.isEmpty()) return null;
			vt = queue.poll();
		}
		// Update state
		TaraLog.info(this, "Receive new view tuple " + vt);
		if (vt.creator.type == NodeType.VIEW_SOURCE) {
			if (vt.view <= view.current) return null;
			view.current = vt.view;
		} else {
			if (!view.update(vt.creator.id, vt.view)) return null;
		}
		
		// Publish new view
		this.output = new ViewTuple(id, partition, view.current);
		TaraLog.info(this, "Publishing new view " + this.output);
		return new Values(this.output, partition);
	}

	@Override
	protected Object generateMsgId(Object value) {
		return ((ViewTuple) value).view;
	}

	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		declarer.declare(new Fields("tuple", "partition"));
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
		// Emit new view periodically (so that restarted nodes can catch up without a view change)
		synchronized(collector) {
			collector.emit(new Values(this.output, partition));
		}
	}
	
	private WebTarget connectSource(int id) {
		String server = TaraConfig.getServer("viewSource", id);
		URI uri = UriBuilder.fromUri("http://" + server).port(TaraConfig.VIEW_SOURCE_BASE_PORT + id).build();
		return ClientBuilder.newClient().register(JacksonFeature.class).target(uri).path("/source");
	}
	
	public void receiveViewTuple(ViewTuple v) {
		queue.add(v);
	}
	
	// Web service for receiving values from ViewSinks
	@Singleton
	@Path("/source")
	public static class ViewSourceWebService {
		private ViewSource source;
		
		public ViewSourceWebService() {
			this.source = ViewSource.instance;
		}
		
		@POST
		@Consumes("application/json")
		public void receive(ViewTuple v) {
			source.receiveViewTuple(v);
		}	
	}
}
