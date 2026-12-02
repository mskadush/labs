# Lab 14, Nomad: cAdvisor on every node, registered in the service catalogue so Prometheus finds each one.
job "cadvisor" {
  datacenters = ["dc1"]
  type        = "system"

  group "cadvisor" {
    network {
      mode = "host"
      port "cadvisor" { static = 8085 }
    }
    service {
      name     = "cadvisor"
      port     = "cadvisor"
      provider = "nomad"
    }
    task "cadvisor" {
      driver = "docker"
      config {
        image        = "gcr.io/cadvisor/cadvisor:v0.49.1"
        network_mode = "host"
        privileged   = true
        args         = ["-port=8085"]
        volumes = [
          "/:/rootfs:ro",
          "/var/run:/var/run:ro",
          "/sys:/sys:ro",
          "/var/lib/docker/:/var/lib/docker:ro",
        ]
      }
      resources {
        cpu    = 200
        memory = 256
      }
    }
  }
}
