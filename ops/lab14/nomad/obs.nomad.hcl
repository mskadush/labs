# Lab 14, Nomad observability: Prometheus (nomad_sd finds every web allocation and every cAdvisor).
job "obs" {
  datacenters = ["dc1"]
  type        = "service"

  group "prometheus" {
    constraint {
      attribute = "${meta.role}"
      value     = "data"
    }
    network {
      mode = "host"
      port "prom" { static = 9090 }
    }
    task "prometheus" {
      driver = "docker"
      config {
        image        = "prom/prometheus:v2.55.1"
        network_mode = "host"
        args         = ["--config.file=/etc/prometheus/prometheus.yml", "--web.enable-remote-write-receiver"]
        volumes      = ["local/prometheus.yml:/etc/prometheus/prometheus.yml"]
      }
      template {
        destination = "local/prometheus.yml"
        data        = <<-EOT
        global: { scrape_interval: 5s }
        scrape_configs:
          - job_name: web
            metrics_path: /metrics
            nomad_sd_configs: [{ server: "http://127.0.0.1:4646", refresh_interval: 5s }]
            relabel_configs:
              - { source_labels: [__meta_nomad_service], regex: web, action: keep }
          - job_name: cadvisor
            nomad_sd_configs: [{ server: "http://127.0.0.1:4646", refresh_interval: 5s }]
            relabel_configs:
              - { source_labels: [__meta_nomad_service], regex: cadvisor, action: keep }
        EOT
      }
      resources {
        cpu    = 300
        memory = 512
      }
    }
  }
}
