package tara.nodes.bolts;

import java.util.HashMap;
import java.util.Map;

import org.apache.heron.api.bolt.OutputCollector;
import org.apache.heron.api.topology.OutputFieldsDeclarer;
import org.apache.heron.api.topology.TopologyContext;
import org.apache.heron.api.tuple.Fields;
import org.apache.heron.api.tuple.Tuple;
import org.apache.heron.api.tuple.Values;

import tara.TaraConfig;
import tara.TaraLog;
import tara.types.Mode;
import tara.types.ProgressOpinions;
import tara.types.tuples.BaseTuple;
import tara.types.tuples.ProgressTuple;
import tara.types.tuples.ViewTuple;

public class Controller extends ProviderBolt {
	private static final long serialVersionUID = -8444367742034280019L;
	
	// State
	private int partition;
	private Map<Integer, Long> reports;
	private ProgressOpinions ordered;
	private int[] target;
	private int[] actual;
	private long timeout;
	private long deadline;
	private Observer view;
	private Mode mode;
	
	public Controller() {
		// Initialization done in prepare()
	}

	@Override
	public NodeType type() { return NodeType.CONTROLLER; }
	
	@Override
	public void prepare(Map<String, Object> heronConf, TopologyContext context, OutputCollector collector) {
		super.prepare(heronConf, context, collector);
		
		// Initialize state
		long now = System.nanoTime();
		this.partition = TaraConfig.getPartition(this.id.id);
		this.reports = new HashMap<>();
		for (int i=0; i < TaraConfig.REQUEST_SOURCES; i++) {
			if (i % TaraConfig.PARTITIONS == 0) this.reports.put(i, now);
		}
		this.ordered = new ProgressOpinions(TaraConfig.EXECUTORS, TaraConfig.REQUEST_SOURCES);
		this.target = new int[TaraConfig.REQUEST_SOURCES];
		this.actual = new int[TaraConfig.REQUEST_SOURCES];
		this.timeout = TaraConfig.CONTROLLER_TIMEOUT * 1000000; // Convert from ms to ns
		this.deadline = Long.MAX_VALUE;
		this.view = new Observer(TaraConfig.VIEW_SOURCES);
		this.mode = Mode.NORMAL;
		
		// Start thread to periodically check for timeouts
		new Thread(() -> {
			while(true) {
				periodically();
				try { Thread.sleep(TaraConfig.OBSERVER_POLL); } catch (InterruptedException e) {}
			}
		}).start();
	}
	
	@Override
	public void execute(Tuple input) {
		TaraLog.info(this, "Received tuple " + input);
		BaseTuple tuple = (BaseTuple) input.getValue(0);
		// Receive different tuples from different sources
		switch (tuple.creator.type) {
		case REQUEST_SOURCE:
		case EXECUTOR:
			processProgress((ProgressTuple) tuple);
			break;
		case VIEW_SOURCE:
			processView((ViewTuple) tuple);
			if(TaraConfig.ALO) synchronized(collector) { collector.ack(input); }
			break;
		default:
			TaraLog.warning(this, "Tuple from unexpected source in Proposer " + input);
			break;
		}
	}

	private void processProgress(ProgressTuple pt) {
		// Check mode
		if (mode == Mode.IDLE) return;
		
		// Update progress information
		if (pt.creator.type == NodeType.REQUEST_SOURCE) {
			if (pt.progress[pt.creator.id] <= target[pt.creator.id]) return;
			target[pt.creator.id] = pt.progress[pt.creator.id];
			reports.put(pt.creator.id, System.nanoTime());
		} else {
			if (leq(pt.progress, ordered.get(pt.creator.id))) return;
			ordered.put(pt.creator.id, pt.progress);
			int[] p = ordered.highest(TaraConfig.F+1);
			if (!leq(p, actual)) timeout = TaraConfig.CONTROLLER_TIMEOUT * 1000000; // Convert from ms to ns
			actual = p;
		}
		
		// Update deadline
		deadline();
	}
	
	private boolean leq(int[] a, int[] b) {
		for (int i=0; i<a.length; i++) {
			if (a[i] > b[i]) return false;
		}
		return true;
	}
	
	private void processView(ViewTuple vt) {
		// Update view information
		if (!view.update(vt.creator.id, vt.view)) return;
		
		// Enable monitoring
		target =  new int[TaraConfig.REQUEST_SOURCES];
		mode = Mode.NORMAL;
		
		// Update deadline
		deadline();
	}
	
	private void deadline() {
		long time = Long.MAX_VALUE;
		for (int i = 0; i < TaraConfig.REQUEST_SOURCES; i++) {
			if (i % TaraConfig.PARTITIONS == 0) {
				if (actual[i] < target[i]) time = Math.min(time, reports.get(i) + timeout);
			}
		}
		deadline = time;
	}
	
	@Override
	public void declareOutputFields(OutputFieldsDeclarer declarer) {
		declarer.declare(new Fields("tuple", "partition"));
	}
	
	private void periodically() {
		// Check deadline
		if (mode == Mode.IDLE) return;
		if (System.nanoTime() < deadline) return;
		
		// Disable monitoring
		timeout = timeout * 2;
		mode = Mode.IDLE;
		
		// Publish new view
		ViewTuple vt = new ViewTuple(id, partition, view.current + 1);
		TaraLog.info(this, "Timeout triggered! Enacting view change " + vt);
		synchronized (collector) {
			collector.emit(new Values(vt, partition));
		}
	}



}
