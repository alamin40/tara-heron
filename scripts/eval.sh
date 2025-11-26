#!/bin/bash

if [ -z $1 ]; then
    echo "USAGE: $0 <folder"
fi
FOLDER=$1

SCRIPT_HOME=$(cd `dirname $0` && pwd)
# Merge data
$SCRIPT_HOME/merge_folder.sh $FOLDER

# Gererate plots
$SCRIPT_HOME/plot.sh $FOLDER
