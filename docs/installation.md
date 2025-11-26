# Installation

To setup [Heron](https://github.com/apache/incubator-heron) on a server, the following steps must be taken. There is a slight difference in setting up a leader node (that takes care of scheduling) or a follower node (that executes the heron clients).

## Required Packages
The following should install all required packages. The lists of required packages for each tool are also  linked in the respective descriptions below.

```
sudo apt-get install wget git make g++-7 autoconf automake build-essential libtool openjdk-11-jdk python3-dev python3-venv libcppunit-dev ant pkg-config software-properties-common gnupg python-dev python-six python-virtualenv libcurl4-nss-dev libsasl2-dev libsasl2-modules maven libapr1-dev libsvn-dev zlib1g-dev iputils-ping

# Create symlinks for old g++ version (if necessary)
ln -s /usr/bin/g++-7 ~/bin/g++
ln -s /usr/bin/gcc-7 ~/bin/gcc

ln -s /usr/bin/x86_64-linux-gnu-gcc-7 ~/bin/x86_64-linux-gnu-gcc
ln -s /usr/bin/x86_64-linux-gnu-g++-7 ~/bin/x86_64-linux-gnu-g++
```

**Note:** Mesos 1.11.0 needs to be build with gcc-7 as with gcc-8 some warnings will cause the installation to fail. Alternatively, removing the -Werror flag from the Makefile *should* also fix this issue.

## Mesos
[Mesos](http://mesos.apache.org/) is used for scheduling. and needs to be installed on all nodes.

You can use the following commands to install Mesos 1.11.0 in your current folder (assuming all required packages are already installed).

Please be aware that the `make` command can take up to two hours.

```
# Download
wget https://downloads.apache.org/mesos/1.11.0/mesos-1.11.0.tar.gz
tar -zxf mesos-1.11.0.tar.gz
cd mesos-1.11.0/

# Configure and build
mkdir build
cd build
../configure
make
```

The installation guide this is based on and the list of required packages can be found [here](http://mesos.apache.org/documentation/latest/building/).

## Zookeeper
To use the latest version of [Zookeeper](https://zookeeper.apache.org/), one can download the latest build including the bin files from the [official website](https://zookeeper.apache.org/releases.html).

Zookeeper is only required on a **Leader** node.

```
wget https://downloads.apache.org/zookeeper/zookeeper-3.6.2/apache-zookeeper-3.6.2-bin.tar.gz
tar -zxf apache-zookeeper-3.6.2-bin.tar.gz
```

## Bazel
To install Heron, [Bazel](https://bazel.build/) is required. You can find an installation guide for Bazel [here](https://docs.bazel.build/versions/master/install-ubuntu.html).

**Note:** Heron currently still needs Bazel 3.7.2

### As apt repository
It can easily be installed as a package. Depending on your system, this might however install a current g++/gcc version as dependency. If you explicitly installed gcc-7 for Mesos and do not want to switch between versions here, you can also install Bazel as binary (shown below).

```
# Add package source
sudo apt install curl gnupg
curl -fsSL https://bazel.build/bazel-release.pub.gpg | gpg --dearmor > bazel.gpg
sudo mv bazel.gpg /etc/apt/trusted.gpg.d/
echo "deb [arch=amd64] https://storage.googleapis.com/bazel-apt stable jdk1.8" | sudo tee /etc/apt/sources.list.d/bazel.list

# Install Bazel
sudo apt update && sudo apt install bazel-3.7.2
```

### As binary

```
wget https://github.com/bazelbuild/bazel/releases/download/3.7.2/bazel-3.7.2-installer-linux-x86_64.sh
chmod +x bazel-3.7.2-installer-linux-x86_64.sh
sudo ./bazel-3.7.2-installer-linux-x86_64.sh
```

## Heron
After installing Bazel, you can install Heron as instructed [here](https://github.com/apache/incubator-heron/blob/master/website2/docs/getting-started-local-single-node.md).

Heron needs to be build from source using Bazel:

```
# Clone git
git clone https://github.com/apache/incubator-heron.git
cd incubator-heron

# Prepare installation (can take up to 45 minutes)
bazel --output_user_root=[bazel_folder] build --config=[platform] scripts/packages:binpkgs

# Install Heron
./bazel-bin/scripts/packages/heron-install.sh --user
```

When building Heron with Bazel, two parameters need to be set:
  * The `--config` parameter describes the platform and can be one of the following: ubuntu, debian, darwin
  * With the `--output_user_root` parameter one can define a custom folder for the Bazel installation (default is the home folder). As this folder can take up to 6GB of space after the Heron installation, this is recommended.

The installation can be verified by running `heron version`.

A list of the required packages can be found [here](https://heron.incubator.apache.org/docs/compiling-overview).