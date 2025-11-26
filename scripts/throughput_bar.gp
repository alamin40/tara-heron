#!/usr/bin/gnuplot

# NOTE: This script needs to be called *in* the test folder
files = system("ls -d */")

name = "throughput_bar.pdf"
set terminal pdf
set output name

set key autotitle columnhead

set style data histogram
set style histogram errorbars linewidth 1.5

set style fill solid 0.4
set bars front

set ylabel "Average Throughput"
set xlabel ""

plot for [i=1:words(files)] word(files, i).'/bar.data' using 4:5:6:xtic(word(files,i)) title word(files, i)
