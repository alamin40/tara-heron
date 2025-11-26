package tara.nodes.bolts;

import java.util.Map;

import org.apache.heron.api.bolt.OutputCollector;
import org.apache.heron.api.topology.OutputFieldsDeclarer;
import org.apache.heron.api.topology.TopologyContext;
import org.apache.heron.api.tuple.Fields;
import org.apache.heron.api.tuple.Tuple;
import org.apache.heron.api.tuple.Values;

import tara.TaraConfig;
import tara.TaraLog;
import tara.types.Record;
import tara.types.RecordWindow;
import tara.types.Request;
import tara.types.Window;
import tara.types.tuples.BaseTuple;
import tara.types.tuples.ConsensusTuple;
import tara.types.tuples.GCTuple;
import tara.types.tuples.RecordTuple;
import tara.types.tuples.TupleType;
import tara.types.tuples.ViewTuple;

public class Committer extends ProviderBolt {
	private static final long serialVersionUID = 1438289742825895087L;

	// State
	private int partition;
	private Window<Request> commits;
	private RecordWindow records;
	private Observer gc;
	private Observer view;
	
	public Committer() {
		// Initialization in open()
	}

	@Override
	public NodeType type() { return NodeType.COMMITTER; }
	
	@Override
	public void prepare(Map<String, Object> heronConf, TopologyContext context, OutputCollector collector) {
		super.prepare(heronConf, context, collector);

		// Initialize state
		this.partition = TaraConfig.getPartition(this.id.id);
		this.commits = new Window<Request>(0, TaraConfig.WINDOW_SIZE);
		this.records = new RecordWindow(0, TaraConfig.WINDOW_SIZE);
		this.gc = new Observer(TaraConfig.GC_SOURCES);
		this.view = new Observer(TaraConfig.VIEW_SOURCES);
	}
	
	
	@Override
	public void execute(Tuple input) {
		TaraLog.info(this, "Received tuple: " + input);
		BaseTuple tuple = (BaseTuple) input.getValue(0);
		// Receive different tuples from different sources
		switch (tuple.creator.type) {
		case PROPOSER:
			// Prososals are never acked
			processProposal((ConsensusTuple) tuple);
			break;
		case GC_SOURCE:
			processGC((GCTuple) tuple);
			if(TaraConfig.ALO) collector.ack(input);
			break;
		case VIEW_SOURCE:
			processView((ViewTuple) tuple);
			if(TaraConfig.ALO) collector.ack(input);
			break;
		default:
			TaraLog.warning(this, "Tuple from unexpected source in Committer " + input);
			break;
		}
	}

	private void processProposal(ConsensusTuple ct) {
		// Check proposal
		if (ct.view != view.current) return;
		if (!commits.appendable(ct.snr)) return;
		
		// Update state
		commits.append(ct.request);
		
		// Publish commit
		ConsensusTuple commit = new ConsensusTuple(id, partition, ct.snr, ct.view, ct.request);
		collector.emit(new Values(commit, partition, TupleType.CONSENSUS));
	}
	
	private void processGC(GCTuple gt) {
		// Process tuple
		if (!gc.update(gt.creator.id, gt.snr())) return;
		
		// Garbage collection
		TaraLog.info(this, "Moving window to " + gc.current);
		commits.move(gc.current);
		records.move(gc.current);
		return;
	}
	
	private void processView(ViewTuple vt) {
		// Update view information
		int old = view.current;
		if (!view.update(vt.creator.id, vt.view)) return;
		
		// Perform view change
		for (int i=commits.min(); i < commits.pos(); i++) {
			records.put(i, new Record(old, commits.get(i)));
		}
		commits.reset();
		
		// Publish records
		RecordTuple record = new RecordTuple(id, partition, view.current, records);
		TaraLog.info(this, "Publish records for new view : " + record);
		collector.emit(new Values(record, partition, TupleType.RECORD));
		return;
	}

	
	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		declarer.declare(new Fields("tuple", "partition", "type"));
	}
}
