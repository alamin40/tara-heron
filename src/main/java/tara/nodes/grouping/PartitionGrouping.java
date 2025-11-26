package tara.nodes.grouping;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import org.apache.heron.api.grouping.CustomStreamGrouping;
import org.apache.heron.api.topology.TopologyContext;

import tara.TaraConfig;

public class PartitionGrouping implements CustomStreamGrouping {
	private static final long serialVersionUID = 146254852691711838L;

	protected Map<Integer, List<Integer>> partitions;
	protected List<Integer> empty;
	
	@Override
	public void prepare(TopologyContext context, String component, String streamId, List<Integer> targetTasks) {
		this.partitions = new HashMap<Integer, List<Integer>>();
		for (int i=0; i < TaraConfig.PARTITIONS; i++) {
			this.partitions.put(i, new LinkedList<Integer>());
		}
		int min = Integer.MAX_VALUE;
		for (Integer tt : targetTasks) {
			min = Math.min(min, tt);
		}
		for (Integer tt : targetTasks) {
			int p = TaraConfig.getPartition(tt-min);
			partitions.get(p).add(tt);
		}
		this.empty = new LinkedList<>();
	}

	@Override
	public List<Integer> chooseTasks(List<Object> values) {
		// No partition set
		if (values.size() < 2) return empty;
		
		// Partition is stored at index 1
		Integer p = (Integer) values.get(1);
		return this.partitions.get(p);
	}
}
