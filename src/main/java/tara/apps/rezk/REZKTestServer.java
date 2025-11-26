package tara.apps.rezk;

import java.nio.ByteBuffer;

import tara.apps.rezk.common.REZKOperation;
import tara.apps.rezk.common.REZKRequest;
import tara.apps.rezk.datatree.REZKDataTree;
import tara.apps.rezk.datatree.REZKInMemoryDataTree;
import tara.apps.rezk.util.REFITByteString;
import tara.types.Payload;

public class REZKTestServer extends REZKServer {

	protected REZKTestServer(REZKDataTree tree) {
		super(tree);
	}

	public REZKTestServer() {
		this(new REZKInMemoryDataTree());
	}

	@Override
	public void init() {
		super.init();
	}

	public static byte[] createNodeData(int nodeID) {
		byte[] data = new byte[Math.max(2, REZKConfiguration.REPLY_SIZE)];
		data[0] = (byte) (nodeID & 0xff);
		data[1] = (byte) (nodeID >> 8);
		return data;
	}

	public static boolean verifyNodeData(int nodeID, byte[] data) {
		if (data.length != Math.max(2, REZKConfiguration.REPLY_SIZE)) return false;
		if (data[0] != (byte) (nodeID & 0xff) || data[1] != (byte) (nodeID >> 8)) return false;
		for (int i = 2; i < data.length; i++) {
			if (data[i] != 0) {
				return false;
			}
		}
		return true;
	}

	// Verify request and reply sizes for certain szenarios as well as checkpoint size
	public static void main(String[] args) {
		REZKServer  server = new REZKServer(new REZKInMemoryDataTree());
		server.init();
		ByteBuffer buffer; REZKRequest request; Payload p; byte[] response; byte[] checkpoint;
		
		// Increment
		String path = "/counter";
		// initialization
		buffer = ByteBuffer.allocate(4).putInt(0);
		request = new REZKRequest(REZKOperation.CREATE, new REFITByteString(path));
		request.setData(buffer.array());
		request.setSequential(false);
		
		buffer = ByteBuffer.allocate(request.calculatePayloadSize());
		request.serialize(buffer);
		p = new Payload(0, 0, buffer.array());
		response = server.execute(p);
		
		request = new REZKRequest(REZKOperation.INCREMENT, new REFITByteString(path));
		System.out.println("Increment request: " + request.calculatePayloadSize());
		
		buffer = ByteBuffer.allocate(request.calculatePayloadSize());
		request.serialize(buffer);
		p = new Payload(0, 0, buffer.array());
		response = server.execute(p);
		System.out.println("Increment response: " + response.length);
		
		checkpoint = server.getState();
		System.out.println("Checkpoint 1 node: " + checkpoint.length);
		System.out.println();
		
		// Write & Read
		// initialization
		path = "/node1";
		buffer = ByteBuffer.allocate(4).putInt(0);
		request = new REZKRequest(REZKOperation.CREATE, new REFITByteString(path));
		request.setData(buffer.array());
		request.setSequential(false);
		
		buffer = ByteBuffer.allocate(request.calculatePayloadSize());
		request.serialize(buffer);
		p = new Payload(0, 0, buffer.array());
		response = server.execute(p);
		// Write
		byte[] data = REZKTestServer.createNodeData(1);
		request = new REZKRequest(REZKOperation.SET_DATA, new REFITByteString(path));
		request.setData(data);
		request.setVersion(-1);
		System.out.println("Write request: " + request.calculatePayloadSize());;
		
		buffer = ByteBuffer.allocate(request.calculatePayloadSize());
		request.serialize(buffer);
		p = new Payload(0, 0, buffer.array());
		response = server.execute(p);
		System.out.println("Write response: " + response.length);
		
		// Read
		request = new REZKRequest(REZKOperation.GET_DATA, new REFITByteString(path));
		request.setWatch(false);
		System.out.println("Read request: " + request.calculatePayloadSize());
		
		buffer = ByteBuffer.allocate(request.calculatePayloadSize());
		request.serialize(buffer);
		p = new Payload(0, 0, buffer.array());
		response = server.execute(p);
		System.out.println("Read response: " + response.length);
		
		checkpoint = server.getState();
		System.out.println("Checkpoint 2 nodes: " + checkpoint.length);
		
		
	}
	
}
