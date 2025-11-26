package tara.apps.counter;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

import tara.apps.util.Benchmarking;
import tara.nodes.bolts.Client;
import tara.types.Payload;

public class CounterClient {
	
	private static final String USAGE = "Usage: CounterClient <id> [outFile]";
	
	public static Benchmarking bench;

	public static void main(String[] args) throws InterruptedException, IOException {
		if (args.length < 1) {
			System.out.println(USAGE);
			return;
		}
		Client client = new Client((short) Integer.parseInt(args[0]));
		if (!client.connect()) {
			System.out.println("Could not connect to frontends. Aborting!");
			return;
		}
		// Start Benchmarking Thread
		FileWriter file = null;
		if (args.length > 1) {
			file = new FileWriter(args[1]);
		}
		bench = new Benchmarking(file, 1000);
		
		while(true) {
			long start = System.nanoTime();
			Payload res = client.invoke(null);
			long end = System.nanoTime();
			bench.updateBenchmark(end - start);
			if (res  == null) {
				System.out.println("Could not get result! Aborting");
				break;
			}
		}
	}

}