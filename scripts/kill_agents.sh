#!/bin/bash

agents=("$@")

for a in ${agents[@]}; do
	ssh $a "screen -XS agent quit"
done
