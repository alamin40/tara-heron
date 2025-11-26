package tara.apps.rezk;

public class REZKConfiguration {
	public static final int REPLY_SIZE = 4096;
	public static final int NR_OF_NODES = 5;
	public static final int TOTAL_NR_OF_CLIENTS = 1;
	public static final int ACTIVE_NODES = 5;
	public static final boolean ONLY_CONSISTENT = true;
	public static final int CLIENT_WARM_UP_SECONDS = 20;
	public static final double READ_WRITE_RATIO = 0.5;
	
	// Benchmarking
	public static final String OUTPUT_DIRECTORY = "out";
	public static final String OUTPUT_ID = "client";
}
