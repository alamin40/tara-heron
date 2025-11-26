package tara.nodes.bolts;

import java.util.Map;

import org.apache.heron.api.bolt.BaseRichBolt;
import org.apache.heron.api.bolt.OutputCollector;
import org.apache.heron.api.topology.TopologyContext;

import tara.TaraConfig;
import tara.types.tuples.BaseTuple.NodeId;

public abstract class ProviderBolt extends BaseRichBolt {
	private static final long serialVersionUID = 6599642235848151002L;

	protected OutputCollector collector;
	protected NodeId id;

	@Override
	public void prepare(Map<String, Object> heronConf, TopologyContext context, OutputCollector collector) {
		// Debugging purposes
		if (context == null) return;
		this.collector = collector;
		this.id = new NodeId(type(), context.getThisTaskIndex());
		
		// Disable Nagle
		System.setProperty("sun.net.httpserver.nodelay", "true");
		
		TaraConfig.initializeZookeeper(true);
		TaraConfig.setGlobalIds(context);
		TaraConfig.initializeServerContainerMapping(context.getThisTaskId());
	}

	@Override
	public void cleanup() {
		super.cleanup();
		
		// Cleanup Zookeeper
		try {
			TaraConfig.cleanupZookeeper();
		} catch (InterruptedException e) {
			// Ignore
		}
	}
	
	public abstract NodeType type();
}
