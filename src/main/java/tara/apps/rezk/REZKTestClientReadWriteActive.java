package tara.apps.rezk;

import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

import tara.apps.rezk.common.REZKStat;
import tara.apps.util.IntervalStatistics;
import tara.apps.util.Time;
import tara.nodes.bolts.Client;

public class REZKTestClientReadWriteActive extends REZKTestClient {
	private static final String[] paths = new String[REZKConfiguration.NR_OF_NODES];

	private static AtomicLong nextObj = new AtomicLong();
	private int counter = 0;
	private Random rand;

	public REZKTestClientReadWriteActive(Client service, IntervalStatistics stats) {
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
		byte[] data = client.getData(paths[counter], false, null, REZKConfiguration.ONLY_CONSISTENT);
		long endTime = Time.nanoTime.getAsLong();
		statistics.event((long) ((endTime - startTime) / 1000f), service.getNodeID(), "r");

		if (!REZKTestServer.verifyNodeData(counter, data)) throw new Exception("Node contains invalid data");
		incrementCounter();
	}

	private void write() throws Exception {
		byte[] data = REZKTestServer.createNodeData(counter);
		// Invoke operation
		long startTime = Time.nanoTime.getAsLong();
		REZKStat stat = client.setData(paths[counter], data, -1);
		long endTime = Time.nanoTime.getAsLong();
		statistics.event((long) ((endTime - startTime) / 1000f), service.getNodeID(), "w");

		// very unlikely
		if (stat.dataLength != data.length) throw new Exception("Node data size mismatch");
		incrementCounter();
	}

	private void incrementCounter() {
		counter = (int) (nextObj.incrementAndGet() % REZKConfiguration.ACTIVE_NODES);
	}
}
