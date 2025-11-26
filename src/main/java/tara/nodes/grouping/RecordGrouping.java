package tara.nodes.grouping;

import java.util.List;

import tara.types.tuples.TupleType;

public class RecordGrouping extends PartitionGrouping {
	private static final long serialVersionUID = 9049753023920232601L;

	@Override
	public List<Integer> chooseTasks(List<Object> values) {
		// No tuple type set
		if (values.size() < 3) return empty;
		
		TupleType type = (TupleType) values.get(2);
		return (type == TupleType.RECORD) ? super.chooseTasks(values) : empty;
	}
}
