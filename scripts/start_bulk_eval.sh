#!/bin/bash

# Get test folder
if [ -z $1 ]; then
    echo "USAGE: $0 <folder>"
    exit
fi
FOLDER=$1

MAIN_SERVER=refit5
CLIENT_SERVER=(refit11 refit12 refit9 refit1 refit2 refit3 refit4)
TIMEOUT=60
TIME=300

OUTPUT=/dev/null

# Change to scripts directory
SCRIPT_HOME=$(cd `dirname $0` && pwd)
MAIN_DIR=$(cd $SCRIPT_HOME/.. && pwd)

# Timestamp for result name
TIME_STAMP=`date +%Y_%m_%d-%H_%M_%S`

# Search all Test folders
for dir in $FOLDER/*/; do
    testname=$(basename $dir)_$TIME_STAMP
    echo $testname
    dir=$MAIN_DIR/$dir
    cd $MAIN_DIR

    # Copy jar to main server
    scp ${dir}/tara-1.0-SNAPSHOT-jar-with-dependencies.jar $MAIN_SERVER:~/
    if [[ ! $? -eq 0 ]]; then
        echo "Could not copy jar to main server!"
        exit
    fi

    agents=($(cat $dir/agents))
    # Test for different client number
    clients=($(cat $dir/clients))
    for c in ${clients[@]}; do
        # Not enough client servers available
	if (( ($c / 500) > ${#CLIENT_SERVER[@]} )); then
            echo "Not enough client servers given for $c clients!"
            continue
        fi
        # Kill all mesos agents that are not the main agent
        $SCRIPT_HOME/kill_agents.sh "refit11 refit12 refit15 refit16 refit17 refit18"

        # Submit Heron topology
        ssh $MAIN_SERVER "source .zshrc; heron submit mesos tara-1.0-SNAPSHOT-jar-with-dependencies.jar tara.TaraTopology Tara &> $OUTPUT"
        if [[ ! $? -eq 0 ]]; then
            echo "Could not start Heron topology!"
	    # Try stoping and redoing
	    ssh $MAIN_SERVER "source .zshrc; heron kill mesos Tara &> $OUTPUT"
            continue
        fi
        # Wait a few seconds and start agents for topology
        sleep 5
        $SCRIPT_HOME/start_agents.sh "${agents[@]}"

        # Wait a few seconds for topology to start
        echo "Starting test for $testname with $c clients"
        sleep 20

        # Start maximum of 500 clients per client server
        for i in $(seq 501 500 $c); do
            # Start all but first client in background
            noClients=$(( $c - $i < 499 ? $c - $i : 499 ))
            ssh ${CLIENT_SERVER[$(( $i / 500))]} "screen -dm ./start_clients.sh $i $noClients $TIME $TIMEOUT"
        done
        ssh ${CLIENT_SERVER[0]} "./start_clients.sh 1 $(( $c < 500 ? $c : 500 )) $TIME $TIMEOUT"
        if [[ ! $? -eq 0 ]]; then
                echo "Test for $testname $c failed!"
        else
            # Wait for all clients to finish and write
            sleep 10
            ssh -t ${CLIENT_SERVER[0]} "mkdir -p eval/$testname/$c && mv out_* eval/$testname/$c"
        fi

        # Stop topology
        ssh $MAIN_SERVER "source .zshrc; heron kill mesos Tara &> $OUTPUT"
        if [[ ! $? -eq 0 ]]; then
            echo "Could not stop Heron topology!"
            exit 1
        fi
    done

    echo "Cleanup"
    # Cleanup agents
    $SCRIPT_HOME/cleanup_mesos.sh "${agents[@]}"

    # Kill agents at the end of the run
    $SCRIPT_HOME/kill_agents.sh "${agents[@]}"

    # Copy results & config to correct folder
    scp -r $CLIENT_SERVER:~/eval/$testname eval/new/
    mkdir -p eval/new/$testname/config
    cp -r $dir/* eval/new/$testname/config
done
