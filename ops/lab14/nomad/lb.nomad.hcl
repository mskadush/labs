# Lab 14, Nomad has no load balancer built in: Traefik reads the Nomad service catalogue (provider = "nomad")
# and listens on :8080 on the host, so the k6 target is the same on all three engines.
job "lb" {
  datacenters = ["dc1"]
  type        = "system"

  group "traefik" {
    network {
      mode = "host"
      port "web" { static = 8080 }
    }
    task "traefik" {
      driver = "docker"
      config {
        image        = "traefik:v3.2.3"
        network_mode = "host"
        args = [
          "--entrypoints.web.address=:8080",
          "--providers.nomad=true",
          "--providers.nomad.endpoint.address=http://127.0.0.1:4646",
          "--providers.nomad.exposedByDefault=false",
          "--ping=true",
        ]
      }
      resources {
        cpu    = 200
        memory = 128
      }
    }
  }
}
