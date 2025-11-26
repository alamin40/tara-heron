package tara.apps.util;

import java.io.FileWriter;
import java.io.IOException;

public class Benchmarking {
	
	private double latencyAvg;
	private long latencyMin;
	private long latencyMax;
	private long throughput;
	private int second;
	
	FileWriter writer;
	
	public final int NS_TO_MS = 1000000;
	
	public Benchmarking(FileWriter writer, int interval) {
		this.writer = writer;
		this.second = 0;
		reset();
		new Thread(() -> {
			while(true) {
				writeBenchmark();
				try {
					Thread.sleep(interval);
				} catch (InterruptedException e) {
					e.printStackTrace();
				}
			}
		}).start();
	}
	
	private void reset() {
		this.latencyAvg = 0;
		this.latencyMin = Integer.MAX_VALUE;
		this.latencyMax = 0;
		this.throughput = 0;
	}
	
	public synchronized void updateBenchmark(long latency) {
		latencyAvg += latency;
		latencyMin = Math.min(latencyMin, latency);
		latencyMax = Math.max(latencyMax, latency);
		throughput++;
	}
	
	
	public void writeBenchmark() {
		String out;
		synchronized (this) {
			double avg = Double.POSITIVE_INFINITY;
			if (throughput > 0) {
				avg = latencyAvg/throughput;
				avg /= NS_TO_MS;
			}
			out = System.currentTimeMillis() + " " + second  + " " + throughput + " " + avg + " (" + latencyMin/NS_TO_MS + "/" + latencyMax/NS_TO_MS + ")\n";
		}	
		try {
			if (writer != null) {
				writer.write(out);
				writer.flush();
			} else {
				System.out.println(out);
			}
		} catch (IOException e) {
			e.printStackTrace();
		}
		reset();
		second++;
	}
}
