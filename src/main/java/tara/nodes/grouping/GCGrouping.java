package tara.nodes.grouping;

import java.util.LinkedList;
import java.util.List;

import org.apache.heron.api.grouping.CustomStreamGrouping;
import org.apache.heron.api.topology.TopologyContext;

import tara.types.tuples.TupleType;

public class GCGrouping implements CustomStreamGrouping {
	private static final long serialVersionUID = 1250462192553106874L;
	
	private List<Integer> targetTasks;
	private List<Integer> empty;
	
	@Override
	public void prepare(TopologyContext context, String component, String streamId, List<Integer> targetTasks) {
		this.targetTasks = targetTasks;
		this.empty = new LinkedList<>();
	}

	@Override
	public List<Integer> chooseTasks(List<Object> values) {
		// No TupleType set
		if (values.size() < 3) return empty; 
		
		TupleType type = (TupleType) values.get(2);
		return (type == TupleType.GC) ? targetTasks : empty;
	}

}
