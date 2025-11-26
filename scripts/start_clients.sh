#!/bin/bash

set -e

if [[ -z $1 || -z $2 || -z $3 || -z $4 ]]; then
    echo "USAGE: $0 <client_start_id> <client_end_id> <test_time> <check_time>"
    exit 1
fi

screen -S tarac -dm java -cp tara-1.0-SNAPSHOT-jar-with-dependencies.jar tara.apps.rezk.REZKTestClientIncrement $1 $2 &> /dev/null
# Give clients some time to start
sleep $4
# Check whether clients started successfully, if not, kill and abort
if [[ ! -f "$HOME/out_$1" ]]; then
    echo "Clients did not start correctly! Abort!"
    screen -XS tarac quit
    exit 1
fi
sleep $(($3-$4))
screen -XS tarac quit
