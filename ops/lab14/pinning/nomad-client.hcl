# Homelab Nomad client: merge into /etc/nomad.d/nomad.hcl, then `sudo systemctl restart nomad`.
# `reserved.cores` keeps core 0's threads (RESERVED from plan.sh) out of what jobs can claim with `cores`.
client {
  enabled = true
  reserved {
    cores = "0"        # replace with the RESERVED threads from plan.sh, e.g. "0,6" on a 12-thread CPU
  }
}
plugin "docker" {
  config {
    allow_privileged = true
  }
}
