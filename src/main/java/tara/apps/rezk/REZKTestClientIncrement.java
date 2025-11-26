package tara.apps.rezk;

import java.io.FileWriter;
import java.io.IOException;
import java.nio.ByteBuffer;

import tara.apps.rezk.common.REZKException;
import tara.apps.util.Benchmarking;
import tara.apps.util.IntervalStatistics;
import tara.apps.util.Time;
import tara.nodes.bolts.Client;

public class REZKTestClientIncrement extends REZKTestClient {
	private String path;
	private int lastCount = 0;
	
	Benchmarking bench;

	public REZKTestClientIncrement(Client service, IntervalStatistics stats) {
		super(service, stats);
		path = "/counter";
	}

	@Override
	protected void init() throws Exception {
		ByteBuffer buffer = ByteBuffer.allocate(4).putInt(0);
		try {
			client.create(path, buffer.array(), false);
		} catch(REZKException e) {
			// This may happen if the node already exists, ignore it
		}
		try {
			this.bench = new Benchmarking(new FileWriter("out_" + service.getNodeID()), 1000);
		} catch (IOException e) {
			e.printStackTrace();
		}
	}
	
	@Override
	protected void work() throws Exception {
		// Invoke operation
		long startTime = Time.nanoTime.getAsLong();
		int count = client.increment(path);
		long endTime = Time.nanoTime.getAsLong();
		bench.updateBenchmark(endTime - startTime);
//		service.getStatistics().event((long) ((endTime - startTime) / 1000f), service.getNodeID(), "i");

		if (count <= lastCount) throw new Exception("Node counts backwards");
		lastCount = count;
	}	
}
