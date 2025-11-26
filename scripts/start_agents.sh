#!/bin/bash

agents=("$@")

for a in ${agents[@]}; do
	ssh $a "screen -S 'agent' -dm ~/mesos/start_agent.sh"
done
