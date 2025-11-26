sudo /srv/scratch/lawniczak/mesos-1.11.0/build/bin/mesos-agent.sh \
	--master=refit5:5050 \
	--no-systemd_enable_support \
	--work_dir=/srv/scratch/lawniczak/mesos \
	--executor_environment_variables='{"LC_ALL": "C.UTF-8","LANG": "C.UTF-8"}' \

