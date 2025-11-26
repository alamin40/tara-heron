package tara.nodes.grouping;

import java.util.LinkedList;
import java.util.List;

import org.apache.heron.api.grouping.CustomStreamGrouping;
import org.apache.heron.api.topology.TopologyContext;

import tara.types.tuples.TupleType;

public class ConsensusGrouping implements CustomStreamGrouping {
	private static final long serialVersionUID = 8881442319486604885L;

	private List<Integer> targetTasks;
	private List<Integer> empty;
	
	@Override
	public void prepare(TopologyContext context, String component, String streamId, List<Integer> targetTasks) {
		this.targetTasks = targetTasks;
		this.empty = new LinkedList<>();
	}
	
	@Override
	public List<Integer> chooseTasks(List<Object> values) {
		// No tuple type set
		if (values.size() < 3) return empty;
		
		TupleType type = (TupleType) values.get(2);
		// Even though ConsensusTuples belong to a partition, this custom grouping
		// is only used between Committer and Executor, so no partition is needed
		return (type == TupleType.CONSENSUS) ? targetTasks : empty;
	}
}
