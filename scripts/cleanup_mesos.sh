#!/bin/bash

# Cleanup mesos agent folders
agents=("$@")

for a in ${agents[@]}; do
	ssh $a "rm -rf /srv/scratch/lawniczak/mesos/slaves 2> /dev/null"
done
