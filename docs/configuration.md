# Configuration

# Heron
When using the Heron client to submit a topology, one can define the cluster the topology is run on.
This directly affects which configuration files are used for the submission of this topology.

The configuration files for a cluster can be found in: `~/.heron/conf/[cluster]`

## Scheduler
Heron offers a variety of schedulers, we use Mesos here.
There is a scheduler configuration (`scheduler.yaml`) in the `.heron/conf/mesos` configuration folder that already includes all required fields.

You need to update the master URI as well as the native library path to match your local setup. In this example, we assume Mesos was installed as described in the [Installation chapter](installation.md).

```
heron.mesos.master.uri: "[master]:5050"
heron.mesos.native.library.path: "[path to mesos]/mesos-1.11.0/build/src/.libs"
```

## State Manager
Heron offers two possible state managers, the local file system or Zookeeper. Which statemanager is used can be defined in `statemgr.yaml`.

If you want to run topologies on a Heron cluster, Zookeeper needs to be used as state manager.
A documentation of the required configuration can be found [here](https://heron.incubator.apache.org/docs/state-managers-zookeeper).

As all servers in the cluster need to access Zookeeper, the connection string needs to be set to something that all servers understand, e.g.:

```
heron.statemgr.connection.string: [master]:2181
```

## Uploader
Heron offers different uploaders (`uploader.yaml`) to distribute the Heron core and the topology across all workers.
Default ist the [local file system uploader](https://heron.incubator.apache.org/docs/uploaders-local-fs), which assumes all server can access the same files. If your setup has this option (e.g. shared homes via NFS), you can use the local system uploader.

Otherwise, the [SCP](https://heron.incubator.apache.org/docs/uploaders-scp) or [HTTP](https://heron.incubator.apache.org/docs/uploaders-http) uploaders are probably the best choice if you do not have access to a cloud storage such as S3 or HDFS.

## Misc
The remaining configuration files for the Heron client
  * client.yaml
  * heron_internals.yaml
  * metrics_sinks.yaml
  * stateful.yaml
  * packing.yaml

(usually) do not need to be changed.

## Heron Tracker & Heron UI
[Heron Tracker](https://heron.incubator.apache.org/docs/user-manuals-heron-tracker-runbook) is a web service that continuously gathers information about the running topology. This can then be viewed on the Heron UI web site.

When not using the local state manager, the configuration file `.heron/conf/heron_tracker.yaml` needs to be updated to query the correct state manager (e.g. Zookeeper).

You can start the Heron Tracker/UI by running `heron tracker` and `heron ui`.

# Mesos
See scripts in script/mesos