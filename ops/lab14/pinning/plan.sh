#!/usr/bin/env bash
# Print the CPU plan from `lscpu -e`: group logical CPUs by physical core (CORE column), keep core 0 for the OS,
# give web, Postgres and the aggressor their own whole cores. Use:  eval "$(./plan.sh)"
# On the 6-core 5650G that leaves five physical cores: web 1, Postgres 1, aggressor 2, one spare.
set -euo pipefail
lscpu -p=CPU,CORE | grep -v '^#' | awk -F, '{c[$2]=c[$2] (c[$2]?",":"") $1} END{for(k in c) print k, c[k]}' | sort -n \
| awk 'NR==1{print "export RESERVED=" $2; next}
       NR==2{print "export WEB_CPUS=" $2; next}
       NR==3{print "export DB_CPUS=" $2; next}
       NR==4{a=$2; next}
       NR==5{print "export AGGR_CPUS=" a "," $2; next}'
