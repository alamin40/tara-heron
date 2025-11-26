package tara.apps.counter;

import java.nio.ByteBuffer;

import tara.types.Application;
import tara.types.Payload;

public class CounterApplication implements Application {
	private static final long serialVersionUID = -7136742983777834270L;

	private int counter;
	
	public CounterApplication() {
		this.counter = 0;
	}
	
	@Override
	public byte[] execute(Payload cmd) {
		counter++;
		
		// Create Result Object
		ByteBuffer buffer = ByteBuffer.allocate(4).putInt(counter);
		return buffer.array();
	}

	@Override
	public byte[] getState() {
		ByteBuffer buffer = ByteBuffer.allocate(4).putInt(counter);
		return buffer.array();
	}

	@Override
	public void applySate(byte[] state) {
		ByteBuffer buffer = ByteBuffer.wrap(state);
		this.counter = buffer.getInt();
	}

	@Override
	public void init() {
		// do nothing
	}
}
