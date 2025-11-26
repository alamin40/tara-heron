#!/usr/bin/gnuplot

# NOTE: This script needs to be called *in* the test folder
files = system("ls -d */")

set key autotitle columnhead
set logscale y

name = "latency.pdf"
set terminal pdf
set output name

set xlabel "Time [s]"
set ylabel "Average Latency [ms]"

plot for [i=1:words(files)] word(files, i).'/merge.data' using 1:2 with lines title word(files, i)
