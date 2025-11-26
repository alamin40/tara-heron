package tara.apps.rezk.datatree;

import java.io.Serializable;
import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import tara.apps.rezk.REZKServer;
import tara.apps.rezk.common.REZKException;
import tara.apps.rezk.common.REZKStat;
import tara.apps.rezk.util.REFITByteString;


public class REZKInMemoryDataTree implements REZKDataTree, Serializable {

	private final Map<REFITByteString, REZKInMemoryDataNode> nodes;
	private static final REFITByteString SLASH = new REFITByteString("/");


	public REZKInMemoryDataTree() {
		this.nodes = new LinkedHashMap<>();
	}


	// ########
	// # TREE #
	// ########

	@Override
	public void init() {
		// Nothing to be done
	}

	@Override
	public void shutdown() throws REZKException {
		// Nothing to be done
	}


	// ###################
	// # REZKClient OPERATIONS #
	// ###################

	@Override
	public void create(REFITByteString path, byte[] data, REZKStat stat) {
		// Create node
		REZKInMemoryDataNode node = new REZKInMemoryDataNode(path);
		node.setStat(stat);
		node.setData(data);
		nodes.put(node.path, node);

		// Add child to parent
		if (SLASH.equals(path)) return;
		REFITByteString parentPath = REZKServer.getParentPath(path);
		REZKInMemoryDataNode parent = nodes.get(parentPath);
		parent.addChild(path);
	}

	@Override
	public void delete(REFITByteString path) {
		// Remove node
		nodes.remove(path);

		// Remove child from parent
		if (SLASH.equals(path)) return;
		REFITByteString parentPath = REZKServer.getParentPath(path);
		REZKInMemoryDataNode parent = nodes.get(parentPath);
		parent.removeChild(path);
	}

	@Override
	public Set<REFITByteString> getChildren(REFITByteString path) {
		REZKInMemoryDataNode node = nodes.get(path);
		return node.children;
	}

	@Override
	public byte[] getData(REFITByteString path, REZKStat stat) {
		REZKInMemoryDataNode node = nodes.get(path);
		if (node == null) return null;
		stat.copyFrom(node.stat);
		return node.data;
	}

	@Override
	public void setData(REFITByteString path, byte[] data, REZKStat stat) {
		REZKInMemoryDataNode node = nodes.get(path);
		node.setStat(stat);
		node.setData(data);
	}


	// ###########
	// # HELPERS #
	// ###########

	@Override
	public REZKStat getStat(REFITByteString path) {
		REZKInMemoryDataNode node = nodes.get(path);
		return (node != null) ? node.stat : null;
	}

	@Override
	public void updateStat(REFITByteString path, REZKStat stat) {
		REZKInMemoryDataNode node = nodes.get(path);
		node.setStat(stat);
	}


	// ###########
	// # UPDATES #
	// ###########
//
//	@Override
//	public void applyUpdates(Collection<REZKUpdate> updates) {
//		for (REZKUpdate update : updates) {
//			switch (update.type) {
//			case CREATE:
//				create(update.path, update.dataArray(), update.stat);
//				break;
//			case DELETE:
//				delete(update.path);
//				break;
//			case SET_DATA:
//				setData(update.path, update.dataArray(), update.stat);
//				break;
//			case SET_STAT:
//				updateStat(update.path, update.stat);
//				break;
//			default:
//				throw new IllegalArgumentException("Unexpected update type: " + update.type);
//			}
//		}
//	}


	// ###############
	// # CHECKPOINTS #
	// ###############

	@Override
	public ByteBuffer createCheckpoint() {
		Queue<ByteBuffer> queue = new LinkedList<ByteBuffer>();
		int size = 0;
		for (final REZKInMemoryDataNode node : nodes.values()) {
			ByteBuffer now = node.serialize();
			queue.add(now);
			size += now.capacity();
		}
		ByteBuffer buffer = ByteBuffer.allocate(size);
		for (ByteBuffer b : queue) {
			buffer.put(b);
		}
		return buffer;
		
	}

//	@Override
//	public void createFuzzyCheckpoint(REZKFuzzyCheckpointContainer checkpoint) throws REZKException {
//		// FIXME implement
//		throw new UnsupportedOperationException("Not implemented yet");
//	}
//
//	@Override
//	public void createFuzzyDiffCheckpoint(Set<?> changelist, Map<Object, REFITCheckpointObject> changedObjects) throws REZKException {
//		// FIXME implement
//		throw new UnsupportedOperationException("Not implemented yet");
//	}
//
//	@Override
//	public void createFuzzyUpdateCheckpoint(Map<?, REFITCheckpointObject> changelist, Collection<REFITCheckpointObject> changedObjects) throws REZKException {
//		// FIXME implement
//		throw new UnsupportedOperationException("Not implemented yet");
//	}

	@Override
	public Map<REFITByteString, REZKStat> applyCheckpoint(ByteBuffer buffer) {
		nodes.clear();
		Map<REFITByteString, REZKStat> stats = new HashMap<>();
		while (buffer.hasRemaining()) {
			REZKInMemoryDataNode node = new REZKInMemoryDataNode(buffer);
			create(node.path, node.data, node.stat);
			stats.put(node.path, node.stat);
		}
		return stats;
	}

}
