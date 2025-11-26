package tara.apps.rezk;

import java.io.File;

import tara.apps.util.IntervalStatistics;
import tara.nodes.bolts.Client;

public abstract class REZKTestClient extends REZKClientThread {
	protected final REZKClient client;

	public REZKTestClient(Client service, IntervalStatistics stats) {
		super(service, stats);
		client = new REZKClient(service);
	}
	
	/*
	 * Starting of Clients
	 */
	public static void main(String[] args) throws InterruptedException {
		int startId = 0;
		int noClients = 1;
		if (args.length > 0) {
			startId = Integer.valueOf(args[0]);
		}
		if (args.length > 1) {
			noClients = Integer.valueOf(args[1]);
		}
		Client.initializeConfig();
		
		for (int i = startId; i < startId + noClients; i++) {
			Client client = new Client((short) i);
			IntervalStatistics stats = new IntervalStatistics(1000, null, new File("out"));
			new Thread(new REZKTestClientIncrement(client, stats)).start();
			// Don't start all clients simultaneously to not overwhelm the servers
			Thread.sleep(10);
		}
	}
}
