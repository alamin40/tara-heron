package tara.nodes.spouts;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;

import org.apache.heron.api.spout.BaseRichSpout;
import org.apache.heron.api.spout.SpoutOutputCollector;
import org.apache.heron.api.topology.TopologyContext;
import org.apache.heron.api.tuple.Values;

import tara.TaraConfig;
import tara.TaraLog;
import tara.nodes.bolts.NodeType;
import tara.types.tuples.BaseTuple.NodeId;

public abstract class ProviderSpout extends BaseRichSpout {
	private static final long serialVersionUID = 4405544478787396142L;

	protected SpoutOutputCollector collector;
	protected NodeId id;
	
	public ProviderSpout() {
		// Replay Mechanism
		if (TaraConfig.ALO) {
			this.pending = new HashMap<Object, Values>();
			this.replay = new LinkedList<ReplayTuple>();
		}
	}
	
	@Override
	public void open(Map<String, Object> conf, TopologyContext context, SpoutOutputCollector collector) {
		this.collector = collector;
		this.id = new NodeId(type(), context.getThisTaskIndex());
		
		// Disable Nagle
		System.setProperty("sun.net.httpserver.nodelay", "true");
		
		TaraConfig.initializeZookeeper(true);
		TaraConfig.setGlobalIds(context);
		TaraConfig.initializeServerContainerMapping(context.getThisTaskId());
	}
	
	@Override
	public void close() {
		super.close();
		try {
			TaraConfig.cleanupZookeeper();
		} catch (InterruptedException e) {
			// Ignore
		}
	}
	
	public abstract NodeType type();

	/********************
	 * Tuple Generation
	 ********************/
	@Override
	public void nextTuple() {
		// Emit all tuples that need to be replayed
		if (TaraConfig.ALO) {
			ReplayTuple tuple;
			while((tuple = replay.poll()) != null) {
				TaraLog.info(this, "Resubmitting " + tuple);
				synchronized (collector) {
					collector.emit(tuple.vals, tuple.msgId);
				}
			}
		}
		// Emit queues pending in incomingQueue
		Values next;
		while((next = generateNextTuple()) != null) {
			Object msgId = generateMsgId(next.get(0));
			if (TaraConfig.ALO && msgId != null) pending.put(msgId, next);
			synchronized (collector) {
				if (TaraConfig.ALO && msgId != null) {
					collector.emit(next, msgId);
				} else {
					collector.emit(next);
				}
			}
		}
	}

	protected abstract Values generateNextTuple();
	protected abstract Object generateMsgId(Object value);

	/*******************
	 * Replay Mechanism
	 ********************/
	private HashMap<Object, Values> pending;
	private Queue<ReplayTuple> replay;
		
	@Override
	public void ack(Object msgId) {
		if (TaraConfig.ALO) pending.remove(msgId);
	}
	
	@Override
	public void fail(Object msgId) {
		if (!TaraConfig.ALO) return;

		if (pending.get(msgId) != null) {
			replay.add(new ReplayTuple(pending.get(msgId), msgId));
		}
	}
	
	private class ReplayTuple {
		public Values vals;
		public Object msgId;
		
		public ReplayTuple(Values vals, Object msgId) {
			this.vals = vals;
			this.msgId = msgId;
		}
		
		@Override
		public String toString() {
			String out = "Replay " + msgId + ": ";
			for (Object o : vals) {
				out += o + " ";
			}
			return out;
		}
	}
}
