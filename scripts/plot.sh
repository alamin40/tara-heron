
if [ -z $1 ]; then
    echo "USAGE: $0 <folder"
fi
FOLDER=$1

SCRIPT_HOME=$(cd `dirname $0` && pwd)
cd $FOLDER
$SCRIPT_HOME/latency_bar.gp
$SCRIPT_HOME/throughput_bar.gp
$SCRIPT_HOME/bulk_latency.gp
$SCRIPT_HOME/bulk_throughput.gp
