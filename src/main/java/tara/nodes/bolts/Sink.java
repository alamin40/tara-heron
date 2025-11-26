package tara.nodes.bolts;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Map;

import org.apache.heron.api.bolt.OutputCollector;
import org.apache.heron.api.topology.OutputFieldsDeclarer;
import org.apache.heron.api.topology.TopologyContext;
import org.apache.heron.api.tuple.Tuple;
import org.glassfish.jersey.jackson.JacksonFeature;

import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import tara.TaraConfig;
import tara.TaraLog;
import tara.types.tuples.BaseTuple;
import tara.types.tuples.GCTuple;
import tara.types.tuples.RecordTuple;
import tara.types.tuples.ViewTuple;

public abstract class Sink extends ProviderBolt {
	private static final long serialVersionUID = 3635199459506346574L;

	private WebTarget source;

	@Override
	public void prepare(Map<String, Object> heronConf, TopologyContext context, OutputCollector collector) {
		super.prepare(heronConf, context, collector);
		
		this.source = connectSource();
	}
	
	private WebTarget connectSource() {
		String server = TaraConfig.getServer(sourceName(), this.id.id);
		URI uri = UriBuilder.fromUri("http://" + server).port(basePort() + this.id.id).build();
		TaraLog.info(this, "Connect to source on " + uri);
		return ClientBuilder.newClient().register(JacksonFeature.class).target(uri).path("/source");
	}
	
	protected abstract int basePort();
	protected abstract String sourceName();
	protected abstract void post(WebTarget source, BaseTuple tuple) throws Exception;
	
	@Override
	public void execute(Tuple input) {
		TaraLog.info(this, "Received tuple: " + input + " from " + input.getSourceComponent() + " " + input.getSourceTask());
		BaseTuple tuple = (BaseTuple) input.getValue(0);
		TaraLog.info(this, "New threshold " + tuple);
		try {
			post(source, tuple);
		} catch (Exception e) {
			e.printStackTrace();
			// Try to reestablish connection
			source = connectSource();
		}
	}

	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		// Nothing
	}
	
	/*************************
	 * Sink Implementations
	 *************************/
	public static class RecordSink extends Sink {
		private static final long serialVersionUID = 8155318793030322441L;

		@Override
		public NodeType type() { return NodeType.RECORD_SINK; }

		@Override
		protected int basePort() { return TaraConfig.RECORD_SOURCE_BASE_PORT; }

		@Override
		protected String sourceName() { return "recordSource"; }

		@Override
		protected void post(WebTarget source, BaseTuple tuple) throws Exception {
			RecordTuple r = (RecordTuple) tuple;
			r.creator = id;
			source.request().post(Entity.json(r)).close();;
		}
	}
	
	public static class GCSink extends Sink {
		private static final long serialVersionUID = -23510411237296662L;

		@Override
		public NodeType type() { return NodeType.GC_SINK; }

		@Override
		protected int basePort() { return TaraConfig.GC_SOURCE_BASE_PORT; }

		@Override
		protected String sourceName() { return "gcSource"; }
		
		@Override
		protected void post(WebTarget source, BaseTuple tuple) throws Exception {
			GCTuple gc = (GCTuple) tuple;
			gc.creator = id;
			source.request().post(Entity.json(gc)).close();
		}
	}
	
	public static class ViewSink extends Sink {
		private static final long serialVersionUID = 2091415538665662238L;

		@Override
		public NodeType type() { return NodeType.VIEW_SINK; }

		@Override
		protected int basePort() { return TaraConfig.VIEW_SOURCE_BASE_PORT; }

		@Override
		protected String sourceName() { return "viewSource"; }

		@Override
		protected void post(WebTarget source, BaseTuple tuple) throws Exception {
			ViewTuple v = (ViewTuple) tuple;
			v.creator = id;
			source.request().post(Entity.json(v)).close();
		}
	}

}
