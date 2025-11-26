package tara.apps.rezk;

import tara.apps.util.IntervalStatistics;
import tara.apps.util.Time;
import tara.nodes.bolts.Client;

public class REZKTestClientQueue extends REZKTestClient {
	private String path;
	private boolean inQueueStep = true;
	private boolean isInitialized = false;
	private int clientID;

	public REZKTestClientQueue(Client service, IntervalStatistics stats) {
		super(service, stats);
		clientID = service.getNodeID();
		path = "/queue";
	}

	@Override
	protected void init() throws Exception {
		// Do nothing?	
	}
	
	@Override
	protected void work() throws Exception {
		if (!isInitialized) {
			clearNodes();
			isInitialized = true;
		}
		if (inQueueStep) {
			queue();
		} else {
			dequeue();
		}
		inQueueStep = !inQueueStep;
	}

	private void clearNodes() throws Exception {
		for (int i = clientID; i < REZKConfiguration.NR_OF_NODES; i += REZKConfiguration.TOTAL_NR_OF_CLIENTS) {
			String np = String.format("%s%05d", "/node", i);
			client.delete(np);
		}
	}

	private void queue() throws Exception {
		byte[] data = REZKTestServer.createNodeData(clientID);
		// Invoke operation
		long startTime = Time.nanoTime.getAsLong();
		client.create(path + "/element", data, true);
		long endTime = Time.nanoTime.getAsLong();
		statistics.event((long) ((endTime - startTime) / 1000f), service.getNodeID(), "q");
	}

	private void dequeue() throws Exception {
		// Invoke operation
		long startTime = Time.nanoTime.getAsLong();
		client.dequeue(path, null);
		long endTime = Time.nanoTime.getAsLong();
		statistics.event((long) ((endTime - startTime) / 1000f), service.getNodeID(), "d");
	}
}
