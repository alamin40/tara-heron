package tara.apps.rezk;

import java.util.Random;

import tara.apps.rezk.common.REZKStat;
import tara.apps.util.IntervalStatistics;
import tara.apps.util.Time;
import tara.nodes.bolts.Client;

public class REZKTestClientReadWriteConflict extends REZKTestClient {
	private static final String[] paths = new String[REZKConfiguration.ACTIVE_NODES];

	private Random rand;

	public REZKTestClientReadWriteConflict(Client service, IntervalStatistics stats) {
		super(service, stats);

		synchronized (paths) {
			if (paths[0] == null) {
				for (int i = 0; i < paths.length; i++) {
					paths[i] = String.format("%s%05d", "/node", i);
				}
			}
		}

		rand = new Random(service.getNodeID());
	}

	@Override
	protected void init() throws Exception {
		// Do nothing?
	}

	@Override
	protected void work() throws Exception {
		if (rand.nextFloat() < REZKConfiguration.READ_WRITE_RATIO) {
			read();
		} else {
			write();
		}
	}

	private void read() throws Exception {
		// Invoke operation
		long startTime = Time.nanoTime.getAsLong();
		int idx = rand.nextInt(paths.length);
		byte[] data = client.getData(paths[idx], false, null, REZKConfiguration.ONLY_CONSISTENT);
		long endTime = Time.nanoTime.getAsLong();
//		service.getStatistics().event((long) ((endTime - startTime) / 1000f), service.getNodeID(), service.isReadWriteConflict() ? "rw" : "r");
		statistics.event((long) ((endTime - startTime) / 1000f), service.getNodeID(), "r");

		//		if (!REZKTestServer.verifyNodeData(idx, data)) throw new Exception("Node contains invalid data");
	}


	private void write() throws Exception {
		byte[] data = REZKTestServer.createNodeData(rand.nextInt(1000));
		// Invoke operation
		long startTime = Time.nanoTime.getAsLong();
		int idx = rand.nextInt(paths.length);
		REZKStat stat = client.setData(paths[idx], data, -1);
		long endTime = Time.nanoTime.getAsLong();
		statistics.event((long) ((endTime - startTime) / 1000f), service.getNodeID(), "w");

		// very unlikely
		if (stat.dataLength != data.length) throw new Exception("Node data size mismatch");
	}
}
