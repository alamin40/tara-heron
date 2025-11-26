#!/usr/bin/python3

import os
import sys


client_prefix = "out_"
out_file = "merge.data"

if __name__ == "__main__":
    if len(sys.argv) < 2:
        print("Usage: merge_client_results.py <folder>")
        sys.exit()
    search_dir = sys.argv[1]
    
    results = {}
    
    # Read data
    for file in os.listdir(search_dir):
        if not file.startswith(client_prefix):
            continue

        for line in open(search_dir + "/" + file):
            # Ignore first line
            if (line.startswith("Second")):
                continue
            parts = line.split()
            second = int(parts[1])
            throughput = int(parts[2])
            avg_lat = float(parts[3])
            lat = parts[4].split("/")
            min_lat = int(lat[0][1:])
            max_lat = int(lat[1][:-1])

            # Set latency to 1000ms when zero throughput
            if throughput == 0:
                avg_lat = 1000
                min_lat = 1000
                max_lat = 1000

            if second in results:
                avg_lat = (results[second][0] + avg_lat) / 2
                min_lat = (results[second][1] + min_lat) / 2
                max_lat = (results[second][2] + max_lat) / 2
                throughput = results[second][3] + throughput
            results[second] = (avg_lat, min_lat, max_lat, throughput)


    total = {'la': -1, 'lmin': -1, 'lmax': -1, 't': -1, 'tmin': -1, 'tmax': -1}
    # Print result
    with open(search_dir + "/" + out_file, 'w+') as f:
        f.write("Second\tAvg. Latency\tMin. Latency\tMax. Latency\tThroughput\n")
        for s, (la, lmin, lmax, t) in sorted(results.items()):
            # Get average throughput and latency for a representative timespan (100 - 200 seconds)
            if s > 100 and s < 200:
                if total['la'] == -1:
                    total = {'la': la, 'lmin': lmin, 'lmax': lmax, 't': t, 'tmin': t, 'tmax': t}
                else:
                    total['la'] = (total['la'] + la) / 2
                    total['lmin'] = (total['lmin'] + lmin) / 2
                    total['lmax'] = (total['lmax'] + lmax) / 2
                    total['t'] = (total['t'] + t) / 2
                    total['tmin'] = min(total['tmin'], t)
                    total['tmax'] = max(total['tmax'], t)

            f.write(str(s) + "\t" + str(la) + "\t" + str(lmin) + "\t" + str(lmax) + "\t" + str(t) + "\n")
        f.close()

    with open(search_dir + "/bar.data", "w+") as f:
        f.write("Avg. Latency\tMin. Latency\tMax. Latency\tAvg. Throughput\tMin. Throughput\tMax. Throughput\n")
        f.write(str(total['la']) + "\t" + str(total['lmin']) + "\t" + str(total['lmax']) + "\t" + str(total['t']) + "\t" + str(total['tmin']) + "\t" + str(total['tmax']) + "\n")
        
            
