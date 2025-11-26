package tara;

import org.apache.heron.api.Config;
import org.apache.heron.api.HeronSubmitter;
import org.apache.heron.api.HeronTopology;
import org.apache.heron.api.exception.AlreadyAliveException;
import org.apache.heron.api.exception.InvalidTopologyException;
import org.apache.heron.api.topology.TopologyBuilder;
import org.apache.heron.common.basics.ByteAmount;
import org.apache.heron.simulator.Simulator;

import tara.apps.rezk.REZKTestServer;
import tara.nodes.bolts.Client;
import tara.nodes.bolts.Committer;
import tara.nodes.bolts.Controller;
import tara.nodes.bolts.Executor;
import tara.nodes.bolts.Proposer;
import tara.nodes.bolts.Sink.*;
import tara.nodes.grouping.ConsensusGrouping;
import tara.nodes.grouping.GCGrouping;
import tara.nodes.grouping.PartitionGrouping;
import tara.nodes.grouping.ProgressGrouping;
import tara.nodes.grouping.RecordGrouping;
import tara.nodes.grouping.RequestGrouping;
import tara.nodes.spouts.GCSource;
import tara.nodes.spouts.RecordSource;
import tara.nodes.spouts.RequestSource;
import tara.nodes.spouts.ViewSource;
import tara.types.Application;
import tara.types.Payload;


public class TaraTopology {
	
	public static HeronTopology createTopology(Application application) {
		TopologyBuilder builder = new TopologyBuilder();
		// Sources
		builder.setSpout("requestSource", new RequestSource(), TaraConfig.REQUEST_SOURCES);
		builder.setSpout("gcSource", new GCSource(), TaraConfig.GC_SOURCES);
		builder.setSpout("viewSource", new ViewSource(), TaraConfig.VIEW_SOURCES);
		builder.setSpout("recordSource", new RecordSource(), TaraConfig.RECORD_SOURCES);
		
		// Processors
		// Proposer
		builder.setBolt("proposer", new Proposer(), TaraConfig.PROPOSERS)
			   .customGrouping("requestSource", new RequestGrouping())
			   .allGrouping("gcSource")
			   .customGrouping("viewSource", new PartitionGrouping())
			   .customGrouping("recordSource", new PartitionGrouping());
		
		// Committer
		builder.setBolt("committer", new Committer(), TaraConfig.COMMITTERS)
			   .customGrouping("proposer", new PartitionGrouping())
			   .allGrouping("gcSource")
			   .customGrouping("viewSource", new PartitionGrouping());
		
		// Executor
		builder.setBolt("executor", new Executor(application), TaraConfig.EXECUTORS)
			   .customGrouping("committer", new ConsensusGrouping())
			   .allGrouping("gcSource")
			   .allGrouping("viewSource");
		
		// Controller
		builder.setBolt("controller", new Controller(), TaraConfig.CONTROLLERS)
			   .customGrouping("requestSource", new ProgressGrouping())
			   .customGrouping("executor", new ProgressGrouping())
			   .customGrouping("viewSource", new PartitionGrouping());
		
		// Sinks
		builder.setBolt("gcSink", new GCSink(), TaraConfig.GC_SINKS)
			   .customGrouping("executor", new GCGrouping());
		builder.setBolt("viewSink", new ViewSink(), TaraConfig.VIEW_SINKS)
			   .customGrouping("controller", new PartitionGrouping());
		builder.setBolt("recordSink", new RecordSink(), TaraConfig.RECORD_SINKS)
			   .customGrouping("committer", new RecordGrouping());

		return builder.createTopology();
	}
	
	public static Config createConfig() {
		Config config = new Config();
		// Basic configuration
		config.setTopologyReliabilityMode(TaraConfig.ALO ? Config.TopologyReliabilityMode.ATLEAST_ONCE : Config.TopologyReliabilityMode.ATMOST_ONCE);
		config.setMessageTimeoutSecs(3);
		
		// Physical Topology
		int containers = TaraConfig.PARTITIONS * (2*TaraConfig.F+1);
		config.setNumStmgrs(containers);
		config.setTopologyContainerMaxNumInstances(11);
		config.setComponentParallelism(11);
		
		// Container resources
		if (TaraConfig.PARTITIONS == 1) {
			config.setContainerCpuRequested(7);
			config.setContainerRamRequested(ByteAmount.fromGigabytes(6));
			config.setContainerDiskRequested(ByteAmount.fromGigabytes(4));
			config.setContainerRamPadding(ByteAmount.fromGigabytes(500));
		} else {
			config.setContainerCpuRequested(2);
			config.setContainerRamRequested(ByteAmount.fromGigabytes(4));
			config.setContainerDiskRequested(ByteAmount.fromGigabytes(4));
			config.setContainerRamPadding(ByteAmount.fromMegabytes(500));
		}
		
		// Component CPU
		double cpuShare = 0.1;
		config.setComponentCpu("requestSource", cpuShare*20); // 2 CPUs for RequestSource
		config.setComponentCpu("gcSource", cpuShare);
		config.setComponentCpu("viewSource", cpuShare);
		config.setComponentCpu("recordSource", cpuShare);

		config.setComponentCpu("proposer", cpuShare);
		config.setComponentCpu("committer", cpuShare);
		config.setComponentCpu("executor", cpuShare*10); // 1 CPU for Executor
		config.setComponentCpu("controller", cpuShare);

		config.setComponentCpu("gcSink", cpuShare);
		config.setComponentCpu("viewSink", cpuShare);
		config.setComponentCpu("recordSink", cpuShare);
		
		// Component RAM
		int ramShare = 250;
		config.setComponentRam("requestSource", ByteAmount.fromMegabytes(2*ramShare));
		config.setComponentRam("gcSource", ByteAmount.fromMegabytes(ramShare));
		config.setComponentRam("viewSource", ByteAmount.fromMegabytes(ramShare));
		config.setComponentRam("recordSource", ByteAmount.fromMegabytes(ramShare));

		config.setComponentRam("proposer", ByteAmount.fromMegabytes(ramShare));
		config.setComponentRam("committer", ByteAmount.fromMegabytes(ramShare));
		config.setComponentRam("executor", ByteAmount.fromMegabytes(2*ramShare));
		config.setComponentRam("controller", ByteAmount.fromMegabytes(ramShare));

		config.setComponentRam("gcSink", ByteAmount.fromMegabytes(ramShare));
		config.setComponentRam("viewSink", ByteAmount.fromMegabytes(ramShare));
		config.setComponentRam("recordSink", ByteAmount.fromMegabytes(ramShare));


		// Component Disk
		int diskShare = 250;
		config.setComponentDisk("requestSource", ByteAmount.fromMegabytes(diskShare));
		config.setComponentDisk("gcSource", ByteAmount.fromMegabytes(diskShare));
		config.setComponentDisk("viewSource", ByteAmount.fromMegabytes(diskShare));
		config.setComponentDisk("recordSource", ByteAmount.fromMegabytes(diskShare));

		config.setComponentDisk("proposer", ByteAmount.fromMegabytes(diskShare));
		config.setComponentDisk("committer", ByteAmount.fromMegabytes(diskShare));
		config.setComponentDisk("executor", ByteAmount.fromMegabytes(diskShare));
		config.setComponentDisk("controller", ByteAmount.fromMegabytes(diskShare));

		config.setComponentDisk("gcSink", ByteAmount.fromMegabytes(diskShare));
		config.setComponentDisk("viewSink", ByteAmount.fromMegabytes(diskShare));
		config.setComponentDisk("recordSink", ByteAmount.fromMegabytes(diskShare));

		return config;
	}

	public static void main(String[] args) throws InvalidTopologyException, AlreadyAliveException, InterruptedException {
		TaraConfig.cleanupZookeeper();
		
		// Create topology
		HeronTopology topology = createTopology(new REZKTestServer());
		Config config = createConfig();

		if (args != null && args.length > 0) {
			HeronSubmitter.submitTopology("Tara", config, topology);
		} else {
			// Simulation
			Simulator sim = new Simulator();
			sim.submitTopology("TaraSimulation", config, topology);
			Thread.sleep(2000);
			Client client = new Client((short) 0);
			client.connect();
			Payload res = client.invoke(null);
			System.out.println(res);
		}
	}
	
}
