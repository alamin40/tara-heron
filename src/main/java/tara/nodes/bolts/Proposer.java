package tara.nodes.bolts;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.apache.heron.api.bolt.OutputCollector;
import org.apache.heron.api.topology.OutputFieldsDeclarer;
import org.apache.heron.api.topology.TopologyContext;
import org.apache.heron.api.tuple.Fields;
import org.apache.heron.api.tuple.Tuple;
import org.apache.heron.api.tuple.Values;

import tara.TaraConfig;
import tara.TaraLog;
import tara.types.Mode;
import tara.types.Record;
import tara.types.Request;
import tara.types.Window;
import tara.types.WindowOpinions;
import tara.types.Windows;
import tara.types.tuples.BaseTuple;
import tara.types.tuples.ConsensusTuple;
import tara.types.tuples.GCTuple;
import tara.types.tuples.RecordTuple;
import tara.types.tuples.RequestTuple;
import tara.types.tuples.ViewTuple;

public class Proposer extends ProviderBolt {
	private static final long serialVersionUID = -6146715230222001383L;
	
	// State
	private int partition;
	private int next;
	private Windows<Request> requests;
	private WindowOpinions<Record> records;
	private Set<Integer> recorded;
	private Observer gc;
	private Observer view;
	private Mode mode;

	public Proposer() {
		// Initialize state in prepare()
	}
	
	@Override
	public NodeType type() { return NodeType.PROPOSER; }
	
	@Override
	public void prepare(Map<String, Object> heronConf, TopologyContext context, OutputCollector collector) {
		super.prepare(heronConf, context, collector);

		// Initialize state
		this.partition = TaraConfig.getPartition(this.id.id);
		this.next = 0;
		this.requests = new Windows<>(TaraConfig.RECORD_SOURCES);
		this.records = new WindowOpinions<>(TaraConfig.COMMITTERS, 0, TaraConfig.WINDOW_SIZE);
		this.recorded = new HashSet<>();
		this.gc = new Observer(TaraConfig.GC_SOURCES);
		this.view = new Observer(TaraConfig.VIEW_SOURCES);
		this.mode = (this.id.id == TaraConfig.getCurrentProposer(view.current, partition)) ? Mode.NORMAL : Mode.IDLE;
		if (mode == Mode.NORMAL) {
			TaraLog.info(this, "I AM THE LEADER NOW " + view.current);
		}
	}

	@Override
	public void execute(Tuple input) {
		TaraLog.info(this, "Received tuple: " + input + " from " + input.getSourceComponent() + " " + input.getSourceTask());
		BaseTuple tuple = (BaseTuple) input.getValue(0);
		// Receive different tuples from different sources
		boolean ack = false;
		switch (tuple.creator.type) {
		case REQUEST_SOURCE:
			ack = processRequest((RequestTuple) tuple);
			break;
		case GC_SOURCE:
			ack = processGC((GCTuple) tuple);
			break;
		case VIEW_SOURCE:
			ack = processView((ViewTuple) tuple);
			break;
		case RECORD_SOURCE:
			ack = processRecord((RecordTuple) tuple);
			break;
		default:
			TaraLog.warning(this, "Tuple from unexpected source " + tuple.creator.type.name() + " in Proposer " + input);
			break;
		}
		// Acknowledge tuple or explicitly fail them
		if (TaraConfig.ALO) {
			if (ack) {
				collector.ack(input);
			} else {
				collector.fail(input);
			}
		}
	}

	private boolean processRequest(RequestTuple rt) {
		if (!requests.get(rt.creator.id).appendable(rt.request.rnr)) {
			// When I am not the current proposer accept all requests that are newer (as I might have missed some)
			if (mode == Mode.IDLE && requests.get(rt.creator.id).pos() < rt.request.rnr) {
				requests.get(rt.creator.id).move(rt.request.rnr);
				requests.get(rt.creator.id).append(rt.request);
				return true;
			} else {
				// Do only ack if it is an old request
				return (requests.get(rt.creator.id).pos() < rt.request.rnr) ? false : true;
			}
		}
		requests.get(rt.creator.id).append(rt.request);
		if (mode != Mode.NORMAL) {
			// move window according to checkpoint
			requests.get(rt.creator.id).move(rt.request.rnr - TaraConfig.CHECKPOINT_INTERVAL);
			return true;
		}
		propose();
		return true;
	}
	
	private void propose() {
		while (next < (gc.current + TaraConfig.WINDOW_SIZE)) {
			// Determine request
			Request r = null;
			// Randomize which request source to query first
			int random = (int) (Math.random() * TaraConfig.REQUEST_SOURCES);
			for (int i=0; i<TaraConfig.REQUEST_SOURCES; i++) {
				int id = (i + random) % TaraConfig.REQUEST_SOURCES;
				Window<Request> win = requests.get(id);
				if (win.min() == win.pos()) continue;
				r = win.get(win.min());
				break;
			}
			if (r == null) break;
			
			// Publish proposal
			ConsensusTuple proposal = new ConsensusTuple(id, partition, next, view.current, r);
			TaraLog.info(this, "New proposal " + proposal);
			collector.emit(new Values(proposal, partition));
			
			// Update state
			next++;
			requests.get(r.source).move(r.rnr + 1);
		}
	}
	
	private boolean processGC(GCTuple gt) {
		// Update gc information
		if (!gc.update(gt.creator.id, gt.snr())) return true;
		
		// garbage collection
		TaraLog.info(this, "Move window to " + gc.current);
		records.move(gc.current);
		if (mode == Mode.NORMAL) propose();
		return true;
	}
	
	private boolean processView(ViewTuple vt) {
		// Update view information
		if (!view.update(vt.creator.id, vt.view)) return true;
		
		// Trigger view change
		TaraLog.info(this, "View change triggered! " + view.current);
		next = gc.current;
		records.clear(next);
		recorded.clear();
		mode = (this.id.id == TaraConfig.getCurrentProposer(view.current, partition)) ? Mode.VIEW_CHANGE : Mode.IDLE;
		return true;
	}
	
	private boolean processRecord(RecordTuple rt) {
		if (mode != Mode.VIEW_CHANGE) {
			// If RecordTuple belongs to a newer view, do not ack it
			return (rt.view > view.current) ? false : true;
		}
		// Check records
		if (rt.view != view.current) {
			// If RecordTuple belongs to a newer view, do not ack it
			return (rt.view > view.current) ? false : true;
		}
		if (recorded.contains(rt.creator.id)) return true;
		TaraLog.info(this, "Processing new record tuple " + rt);
		
		// Store records
		next = Math.max(next, rt.records.min());
		records.move(rt.records.min());
		for (int i=rt.records.min(); i < rt.records.pos(); i++) {
			records.put(rt.creator.id, i, rt.records.get(i));
		}
		recorded.add(rt.creator.id);
		gc.current = Math.max(gc.current, rt.records.min());
		
		// Return if the record information is not yet complete
		if (recorded.size() < TaraConfig.F+1) return true;
		
		// Perform view change
		TaraLog.info(this, "Performing view change now");
		for (int i=gc.current; i < gc.current + TaraConfig.WINDOW_SIZE; i++) {
			// Determine proposal
			Record r = new Record(-1, null);
			for (int j=0; j < TaraConfig.COMMITTERS; j++) {
				if (i >= records.get(j).pos()) continue;
				if (records.get(j, i).view > r.view) r = records.get(j, i);
			}
			next = i;
			if (r.view == -1) break;
			requests.get(r.request.source).move(r.request.rnr + 1);
			
			// publish proposal
			ConsensusTuple proposal = new ConsensusTuple(id, partition, next, view.current, r.request);
			TaraLog.info(this, "Record proposal: " + proposal);
			collector.emit(new Values(proposal, partition));
		}
		
		// Switch mode
		mode = Mode.NORMAL;
		TaraLog.info(this, "I AM THE LEADER NOW " + view.current);
		// Emit any proposals we have already in our queue
		propose();
		return true;
	}

	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		declarer.declare(new Fields("tuple", "partition"));	
	}
}
