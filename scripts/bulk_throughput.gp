#!/usr/bin/gnuplot

# NOTE: This script needs to be called *in* the test folder
files = system("ls -d */")

set key autotitle columnhead

name = "throughput.pdf"
set terminal pdf
set output name

set xlabel "Time [s]"
set ylabel "Throughput"

plot for [i=1:words(files)] word(files, i).'/merge.data' using 1:5 with lines title word(files, i)
