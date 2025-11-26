#!/bin/bash

if [ -z $1 ]; then
    echo "USAGE: $0 <folder"
    exit
fi
FOLDER=$1

SCRIPT_HOME=$(cd `dirname $0` && pwd)
for dir in $FOLDER/*/; do
    $SCRIPT_HOME/merge_client_results.py $dir
done


