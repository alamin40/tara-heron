package tara.apps.rezk;

import tara.apps.util.IntervalStatistics;
import tara.nodes.bolts.Client;

public abstract class REZKClientThread implements Runnable {
	protected final Client service;
	protected final IntervalStatistics statistics;


	public REZKClientThread(Client service, IntervalStatistics stats) {
		this.service = service;
		this.statistics = stats;
	}

	protected abstract void init() throws Exception;
	protected abstract void work() throws Exception;
	
	@Override
	public void run() {
		if (!service.connect()) {
			System.err.println("Could not connect to service!");
			System.exit(1);
		}
		try {
			init();
		} catch (Exception e1) {
			e1.printStackTrace();
			return;
		}
		while (!Thread.currentThread().isInterrupted()) {
			try {
				work();
			} catch (Exception e) {
				e.printStackTrace();
				break;
			}
		}
	}

}
