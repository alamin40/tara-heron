package tara.nodes.grouping;

import java.util.List;

import tara.types.tuples.TupleType;

public class RequestGrouping extends PartitionGrouping {
	private static final long serialVersionUID = 3941838503985361250L;

	@Override
	public List<Integer> chooseTasks(List<Object> values) {
		// No tuple type set
		if (values.size() < 2) return empty;
		
		TupleType type = (TupleType) values.get(2);
		return (type == TupleType.REQUEST) ? super.chooseTasks(values) : empty;
	}
}
