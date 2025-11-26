# Tara on Apache Heron
This repository provides the source code for Tara, a replication protocol tailored to run on top of the stream processing framework [Apache Heron](http://heron.incubator.apache.org/).
For more information on Tara, please refer to the paper [Stream-based State-Machine Replication (Extended Version)](https://arxiv.org/abs/2106.13019) by Laura Lawniczak and Tobias Distler. A version without the additional appendix will also be published on the [EDCC 2021](https://edcc2021.iks.fraunhofer.de/).

## Installation
Detailed instructions on how to install all components required for running Apache Heron on a Mesos cluster can be found [here](docs/installation.md).

## Configuration
Both Heron and the used scheduling cluster (Mesos in this case) need to be configured first.
Please refer to the [configuration guide](docs/configuration.md).

## Licence
Tara is being developed by the [Department of Computer Science 4 at Friedrich-Alexander-Universität Erlangen-Nürnberg](https://sys.cs.fau.de/) and is available under the [GNU Affero General Public License, Version 3 (AGPL v3)](LICENSE.md).