package tara;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import org.apache.heron.api.topology.TopologyContext;
import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.KeeperException;
import org.apache.zookeeper.WatchedEvent;
import org.apache.zookeeper.Watcher;
import org.apache.zookeeper.Watcher.Event.KeeperState;
import org.apache.zookeeper.ZooDefs;
import org.apache.zookeeper.ZooKeeper;

import jakarta.ws.rs.core.UriBuilder;

public class TaraConfig {

	public static final int F = 1;
	public static final int PARTITIONS = 1;
	public static final boolean ALO = true;

	public static final int WINDOW_SIZE = 2000;
	public static final int CHECKPOINT_INTERVAL = 1000;
	public static final long CONTROLLER_TIMEOUT = 2000; // in ms
	
	// Batching
	public static final int BATCH_SIZE = 200;
	public static final int BATCH_TIMEOUT = 1000; // in ms
	
	// Nodes
	// Sources
	public static final int REQUEST_SOURCES = PARTITIONS * (F+1);
	public static final int GC_SOURCES      = 2*F+1;
	public static final int VIEW_SOURCES    = PARTITIONS * (2*F+1);
	public static final int RECORD_SOURCES  = PARTITIONS * (2*F+1);
	
	// Processors
	public static final int PROPOSERS   = PARTITIONS * (F+1);
	public static final int COMMITTERS  = PARTITIONS * (2*F+1);
	public static final int EXECUTORS   = 2*F+1;
	public static final int CONTROLLERS = PARTITIONS * (2*F+1);
	
	// Sinks
	public static final int RESULT_SINKS = REQUEST_SOURCES; // Integrated in Request_Sources
	public static final int GC_SINKS     = 2*F+1;
	public static final int VIEW_SINKS   = PARTITIONS * (2*F+1);
	public static final int RECORD_SINKS = PARTITIONS * (2*F+1);

	// Ports
	public static final int REQUEST_SOURCE_CLIENT_PORT = 11100;
	public static final int GC_SOURCE_BASE_PORT = 11200;
	public static final int VIEW_SOURCE_BASE_PORT = 11300;
	public static final int RECORD_SOURCE_BASE_PORT = 11400;
	public static final int RESULT_SINK_BASE_PORT = 11000;
	public static final int EXECUTOR_SNAPSHOT_BASE_PORT = 11500;
	
	// Observer Polling Interval in ms
	public static final int OBSERVER_POLL = 100;
	
	public static int getPartition(int id) {
		return id % PARTITIONS;
	}
	
	public static int getCurrentProposer(int view, int partition) {
		return view % (PROPOSERS/PARTITIONS) + partition;
	}
	
	// Methods to get physical location of component instances
	private static Map<String, List<Integer>> globalIds;
	public static String[] servers;
	
	// Use Zookeeper to publish which container runs on which physical server
	private static final String ZOOKEEPER = "refit5:2181";
	private static final String ZOOKEEPER_ROOT = "/tara";
	private static ZooKeeper zk;

	public static void initializeZookeeper(boolean create) {
		CountDownLatch connectionLatch = new CountDownLatch(1);
		try {
			zk = new ZooKeeper(ZOOKEEPER, 2000, new Watcher() {
					public void process(WatchedEvent we) {
						if (we.getState() == KeeperState.SyncConnected) connectionLatch.countDown();
					}
			});
			connectionLatch.await();
		} catch (IOException | InterruptedException e) {
			TaraLog.error("Config", "Could not connect to ZooKeeper to get other replicas locations: " + e);
			System.exit(1);
		}
		if (!create) return;
		// Create path nodes if not existing yet
		try {
			zk.create(ZOOKEEPER_ROOT, null, ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
			zk.create(ZOOKEEPER_ROOT + "/containers", null, ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
			zk.create(ZOOKEEPER_ROOT + "/requestSources", null, ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
		} catch (KeeperException e) {
			// This will happen as multiple clients try to create the same node
		} catch (InterruptedException e) {
			TaraLog.error("Config", "Interrupted while creating Zookeeper base path nodes!");
		}
	}
	
	public static void cleanupZookeeper() throws InterruptedException {
		TaraLog.plain("Cleaning up Zookeeper");
		// As this can either be called as cleanup or before starting the topology, we may need to create a
		// ZooKeeper client here
		if (zk == null) {
			CountDownLatch connectionLatch = new CountDownLatch(1);
			try {
				zk = new ZooKeeper(ZOOKEEPER, 2000, new Watcher() {
						public void process(WatchedEvent we) {
							if (we.getState() == KeeperState.SyncConnected) connectionLatch.countDown();
						}
				});
				connectionLatch.await();
			} catch (IOException | InterruptedException e) {
				TaraLog.error("Config", "Could not connect to ZooKeeper: " + e);
				System.exit(1);
			}
		}
		// Delete all Tara information
		// We explicitly don't use ephemeral nodes here as replicas might crash and restart and the information should survive this
		try {
			deleteAll(zk, ZOOKEEPER_ROOT + "/containers", true);
			deleteAll(zk, ZOOKEEPER_ROOT + "/requestSources", true);
		} catch (IOException | InterruptedException | KeeperException e) {
			TaraLog.error("Config", "Could not cleanup ZooKeeper");
		}
		zk.close();
	}

	private static void deleteAll(ZooKeeper zk, String path, boolean keepParent) throws IOException, InterruptedException, KeeperException {
		List<String> children = zk.getChildren(path, false);
		for (String child : children) {
			deleteAll(zk, path + "/" + child, false);
		}
		if (!keepParent) zk.delete(path, -1);
	}
	
	public static void initializeServerContainerMapping(int globalId) {
		int containers = PARTITIONS * (2*F+1);
		servers = new String[containers];

		// Publish own server (only if globalId is set)
		int container = -1;
		if (globalId != -1) {			
			container = (globalId-1) % containers;
			String host = "";
			try {
				host = InetAddress.getLocalHost().getHostName();
			} catch (UnknownHostException e1) {
				TaraLog.error("Config", "Could not retrieve local host name");
				System.exit(1);
			}
			try {
				zk.create(ZOOKEEPER_ROOT + "/containers/" + container, host.getBytes(), ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
			} catch (KeeperException | InterruptedException e) {
				// This is not an error as only one node on container will be successful here anyway
				TaraLog.plain("Publishing container information in ZK failed: " + e.getMessage());
			}
			
			// Get other container servers; wait if necessary
			servers[container] = host;
		}

		for (int i=0; i < containers; i++) {
			if (i == container) continue;
			TaraLog.info("Config", "Retrieving server for container " + i);
			while (true) {
				try {
					byte[] data = zk.getData(ZOOKEEPER_ROOT + "/containers/" + i, false, null);
					servers[i] = new String(data);
					TaraLog.plain("Container " + i + " on host " + servers[i]);
					break;
				} catch (InterruptedException | KeeperException e) {
					TaraLog.plain("Zookeeper information on node " + i + " not yet available... " + e.getLocalizedMessage());
					// wait a second and try again
					try { Thread.sleep(1000); } catch (Exception e2) {}
				}
			}
		}
	}

	public static void publishRequestSourceLocation(int localId) {
		String host = "";
		try {
			host = InetAddress.getLocalHost().getHostName();
		} catch (UnknownHostException e1) {
			TaraLog.error("Config", "Could not retrieve local host name");
			System.exit(1);
		}
		// Add port to Host
		host += ":" + (TaraConfig.REQUEST_SOURCE_CLIENT_PORT + localId);
		try {
			zk.create(ZOOKEEPER_ROOT + "/requestSources/" + localId, host.getBytes(), ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
		} catch (KeeperException | InterruptedException e) {
			TaraLog.error("Config", "Could not publish request source location! " + e);
		}
	}
	
	public static List<URI> getRequestSources() {
		List<URI> uris = new LinkedList<>();
		for (int i=0; i < TaraConfig.REQUEST_SOURCES; i++) {
			// Get host and port from registry
			byte[] data = null;
			try {
				data = zk.getData(ZOOKEEPER_ROOT + "/requestSources/" + i, false, null);
			} catch (KeeperException | InterruptedException e) {
				TaraLog.error("Config", "Could not get request source location from " + i + "! " + e);
				continue;
			}
			String[] array = new String(data).split(":");
			String host = array[0];
			int port = Integer.valueOf(array[1]);
			
			// Build URI for request source
			uris.add(UriBuilder.fromUri("http://" + host).port(port).build());
		}
		return uris;
	}
	
	public static void setGlobalIds(TopologyContext context) {
		globalIds = new HashMap<>();
		for (Map.Entry<Integer, String> e : context.getTaskToComponent().entrySet()) {
			String compoment = e.getValue();
			if (!globalIds.containsKey(compoment)) globalIds.put(compoment, new LinkedList<Integer>());
			globalIds.get(compoment).add(e.getKey());
		}
		// Sort lists for easier lookup
		for (String c : globalIds.keySet()) Collections.sort(globalIds.get(c));
	}
	
	public static List<Integer> getGlobalIds(String component) {
		return globalIds.get(component);
	}
	
	public static String getServer(String component, int localId) {
		List<Integer> gids = getGlobalIds(component);
		return servers[(gids.get(localId)-1) % servers.length];
	}
}
