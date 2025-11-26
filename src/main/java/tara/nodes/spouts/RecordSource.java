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
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriBuilderException;
import tara.TaraConfig;
import tara.TaraLog;
import tara.TaraWebErrorHandler;
import tara.nodes.bolts.NodeType;
import tara.types.tuples.RecordTuple;

public class RecordSource extends ProviderSpout {
	private static final long serialVersionUID = -8801267881249323686L;

	private static RecordSource instance;
	
	private int partition;
	private Queue<RecordTuple> records;
	
	public RecordSource() {
		// Initialization done in open()
	}
	
	@Override
	public NodeType type() { return NodeType.RECORD_SOURCE; }
		
	@Override
	public void open(Map<String, Object> conf, TopologyContext context, SpoutOutputCollector collector) {
		super.open(conf, context, collector);
		
		// Initialize state
		this.partition = TaraConfig.getPartition(this.id.id);
		this.records = new ConcurrentLinkedQueue<RecordTuple>();

		// Start web service for sinks
		// Store this RequestSource to be this JVMs instance
		RecordSource.instance = this;
		URI uri = null;
		try {
			uri = UriBuilder.fromUri("http://" + InetAddress.getLocalHost().getHostAddress())
							.port(TaraConfig.RECORD_SOURCE_BASE_PORT + this.id.id).build();
		} catch (IllegalArgumentException | UriBuilderException | UnknownHostException e) {
			TaraLog.error(this, "Could not start RecordSource web service!");
			e.printStackTrace();
			System.exit(1);
		}
		ResourceConfig config = new ResourceConfig(RecordSourceWebService.class);
		config.register(TaraWebErrorHandler.class);
		config.register(JacksonFeature.class);
		GrizzlyHttpServerFactory.createHttpServer(uri, config);
	}

	@Override
	protected Values generateNextTuple() {
		RecordTuple tuple;
		synchronized(records) {
			if (records.isEmpty()) return null;
			tuple = records.poll();
		}
		tuple.creator = id;
		return new Values(tuple, partition);
	}

	@Override
	protected Object generateMsgId(Object value) {
		return ((RecordTuple) value).view;
	}
	
	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		declarer.declare(new Fields("tuple", "partition"));
	}
	
	public void receiveRecordTuple(RecordTuple r) {
		records.add(r);
	}
	
	// Web service for receiving values from RecordSinks
	@Singleton
	@Path("/source")
	public static class RecordSourceWebService {
		private RecordSource source;
		
		public RecordSourceWebService() {
			this.source = RecordSource.instance;
		}
		
		@POST
		@Consumes("application/json")
		public void receive(RecordTuple r) {
			source.receiveRecordTuple(r);
		}
	}
}
