#!/usr/bin/env bash
# Run inside a Nomad VM. First node (server + client, labelled role=data): node-nomad.sh server
# Second node (client only):                                         node-nomad.sh client <server-ip>
# CPU_TOTAL is Nomad's compute figure in MHz; set explicitly because VMs often fingerprint it as 0.
# NOMAD_VERSION is the apt version glob (book: 1.9.x, verify the patch with `apt-cache madison nomad`).
set -euo pipefail
. "$(dirname "$0")/common.sh"
"$(dirname "$0")/node-docker.sh"
ip=$(node_ip); iface=$(node_iface)
if ! command -v nomad >/dev/null; then
  curl -fsSL https://apt.releases.hashicorp.com/gpg | sudo gpg --dearmor --yes -o /usr/share/keyrings/hashicorp.gpg
  echo "deb [signed-by=/usr/share/keyrings/hashicorp.gpg] https://apt.releases.hashicorp.com $(lsb_release -cs) main" \
    | sudo tee /etc/apt/sources.list.d/hashicorp.list >/dev/null
  sudo apt-get update -qq
  sudo apt-get install -y -qq "nomad=${NOMAD_VERSION:-1.9.*}"
fi
mode=${1:?server|client}
if [ "$mode" = server ]; then
  extra='  meta {
    role = "data"
  }'
  server_block='server {
  enabled          = true
  bootstrap_expect = 1
}'
else
  extra="  servers = [\"${2:?server-ip}:4647\"]"
  server_block=''
fi
sudo tee /etc/nomad.d/nomad.hcl >/dev/null <<HCL
data_dir  = "/opt/nomad/data"
bind_addr = "0.0.0.0"
advertise {
  http = "$ip"
  rpc  = "$ip"
  serf = "$ip"
}
client {
  enabled           = true
  network_interface = "$iface"
  cpu_total_compute = ${CPU_TOTAL:-8000}
$extra
}
$server_block
plugin "docker" {
  config {
    allow_privileged = true
    volumes {
      enabled = true
    }
  }
}
HCL
sudo systemctl enable --now nomad
sleep 5
NOMAD_ADDR=http://$ip:4646 nomad node status || true
echo "export NOMAD_ADDR=http://$ip:4646"
