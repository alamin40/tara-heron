package tara.nodes.bolts;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.util.List;

import tara.TaraConfig;
import tara.TaraLog;
import tara.types.Payload;

public class Client {

	protected int requestNr;
	protected final short id;
	protected final int partition;

	private DataOutputStream dos;
	private DataInputStream dis;

	public Client(short id) {
		this.id = id;
		this.partition = TaraConfig.getPartition(id);
		this.requestNr = 0;
	}
	
	public short getNodeID() { return id; }
	
	private static List<URI> sources;
	
	// This needs to be called at any time before connect
	// (static to avoid Zookeeper load when multiple clients are run in the same JVM)
	public static void initializeConfig() {
		TaraConfig.initializeZookeeper(false);
		TaraConfig.initializeServerContainerMapping(-1);
		
		sources = TaraConfig.getRequestSources();
	}
	
	public boolean connect() {
		if (sources == null) {
			TaraLog.error(this, "Request sources not found! Was initializeConfig() called?");
		}
		TaraLog.info(this, "Initializing Container Mapping");

		// Connect to request source associated with id
		while (true) {
			String host = sources.get(id % TaraConfig.REQUEST_SOURCES).getHost();
			int port = sources.get(id % TaraConfig.REQUEST_SOURCES).getPort();
			TaraLog.info(this, "Try to connect to a request source on: " + host + ":" + port);
			try {
				Socket s = new Socket(host, port);
				s.setTcpNoDelay(true);
				dos = new DataOutputStream(s.getOutputStream());
				dis = new DataInputStream(s.getInputStream());
			} catch (IOException e) {
				e.printStackTrace();
				try { Thread.sleep(1000); } catch (InterruptedException e1) {}
				continue;
			}
			TaraLog.info(this, "Success!");
			break;
		}
		return true;
	}

	public Payload invoke(byte[] a) {
		Payload command = new Payload(id, requestNr++, a);
		// Send request to Frontend(s)
		try {
			Payload.writeDataStream(dos, command);
		} catch (IOException e) {
			TaraLog.error(this, "Error while sending command to requestSource: " + e);
			return null;
		}
		// Wait for result
		try {
			Payload res;
			do {
				res = Payload.readDataStream(dis);
			} while (res.xnr != command.xnr);
			return res;
		} catch (IOException e) {
			TaraLog.error(this, "Could not get result from requestSource: " + e);
		}
		return null;
	}

}
