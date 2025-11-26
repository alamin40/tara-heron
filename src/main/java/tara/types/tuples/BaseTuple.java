package tara.types.tuples;

import java.io.Externalizable;
import java.io.IOException;
import java.io.ObjectInput;
import java.io.ObjectOutput;

import tara.nodes.bolts.NodeType;

public abstract class BaseTuple implements Externalizable {

	public NodeId creator;
	
	public BaseTuple() {}
	public BaseTuple(NodeId creator) {
		this.creator = creator;
	}
	
	/*******************
	 ** SERIALIZATION **
	 *******************/
	@Override
	public void writeExternal(ObjectOutput out) throws IOException {
		out.writeObject(creator);
	}
	
	@Override
	public void readExternal(ObjectInput in) throws IOException, ClassNotFoundException {
		this.creator = (NodeId) in.readObject();
	}
	
	public static class NodeId implements Externalizable {
		public NodeType type;
		public int id;
		
		public NodeId() {};
		public NodeId(NodeType type, int id) {
			this.type = type;
			this.id = id;
		}
		
		/*******************
		 ** SERIALIZATION **
		 *******************/
		@Override
		public void writeExternal(ObjectOutput out) throws IOException {
			out.writeInt(type.ordinal());
			out.writeInt(id);
		}
		@Override
		public void readExternal(ObjectInput in) throws IOException, ClassNotFoundException {
			this.type = NodeType.values()[in.readInt()];
			this.id = in.readInt();
		}
	}
}
