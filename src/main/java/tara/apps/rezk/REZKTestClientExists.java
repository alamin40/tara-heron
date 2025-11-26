package tara.apps.rezk;

import java.util.Random;

import tara.apps.util.IntervalStatistics;
import tara.apps.util.Time;
import tara.nodes.bolts.Client;

public class REZKTestClientExists extends REZKTestClient {
	private static final String[] prePaths = new String[2 * REZKConfiguration.NR_OF_NODES];

	private String[] paths;
	private boolean[] isValidPath;
	private int counter = 0;

	public REZKTestClientExists(Client service, IntervalStatistics stats, int clientId) {
		super(service, stats);

		synchronized (prePaths) {
			if (prePaths[0] == null) {
				for (int i = 0; i < prePaths.length; i++) {
					prePaths[i] = String.format("%s%05d", "/node", i);
				}
			}
		}

		paths = new String[REZKConfiguration.NR_OF_NODES];
		isValidPath = new boolean[paths.length];
		// ensure reproducibility
		Random rand = new Random(clientId);
		for (int i = 0; i < paths.length; i++) {
			int idx = rand.nextInt(prePaths.length);
			paths[i] = prePaths[idx];
			isValidPath[i] = (idx < paths.length);
		}
	}

	@Override
	protected void init() throws Exception {
		// Do nothing?
	}
	
	@Override
	protected void work() throws Exception {
		// Invoke operation
		long startTime = Time.nanoTime.getAsLong();
		boolean exists = client.exists(paths[counter], false, REZKConfiguration.ONLY_CONSISTENT);
		long endTime = Time.nanoTime.getAsLong();
		statistics.event((long) ((endTime - startTime) / 1000f), service.getNodeID(), "e");

		if (exists != isValidPath[counter]) throw new Exception("Node shouldn't exist");
		counter = (counter + 1) % paths.length;
	}
}
