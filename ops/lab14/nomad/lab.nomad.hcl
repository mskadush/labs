# Lab 14, Nomad: nomad job run lab.nomad.hcl   (blocks until the deployment is healthy)
# Bad rollout: nomad job run -var web_image=lab14-web:bad lab.nomad.hcl
variable "web_image" {
  type    = string
  default = "lab14-web:1"
}

job "lab" {
  datacenters = ["dc1"]
  type        = "service"

  group "web" {
    count = 3
    spread {
      attribute = "${node.unique.id}"
    }

    network {
      port "http" {
        to = 8080
      }
    }

    update {
      max_parallel     = 1
      health_check     = "checks"
      min_healthy_time = "10s"
      healthy_deadline = "1m"
      auto_revert      = true
    }
    restart {
      attempts = 10
      interval = "2m"
      delay    = "3s"
      mode     = "delay"
    }
    reschedule {
      delay          = "5s"
      delay_function = "constant"
      unlimited      = true
    }

    service {
      name     = "web"
      port     = "http"
      provider = "nomad"
      tags     = ["traefik.enable=true", "traefik.http.routers.web.rule=PathPrefix(`/`)"]
      check {
        type     = "http"
        path     = "/actuator/health"
        interval = "5s"
        timeout  = "2s"
      }
    }

    task "web" {
      driver = "docker"
      config {
        image      = var.web_image
        ports      = ["http"]
        force_pull = false
      }
      env {
        DB_PASSWORD = "app"
      }
      template {
        env         = true
        destination = "local/db.env"
        data        = <<-EOT
        {{ range nomadService "postgres" }}DB_URL=jdbc:postgresql://{{ .Address }}:{{ .Port }}/disputes
        {{ end }}
        EOT
      }
      resources {
        cpu    = 250
        memory = 512
      }
    }
  }

  group "redis" {
    constraint {
      attribute = "${meta.role}"
      value     = "data"
    }
    network {
      port "redis" {
        to = 6379
      }
    }
    service {
      name     = "redis"
      port     = "redis"
      provider = "nomad"
      check {
        type     = "tcp"
        interval = "5s"
        timeout  = "2s"
      }
    }
    task "redis" {
      driver = "docker"
      config {
        image = "redis:7.4"
        ports = ["redis"]
      }
      resources {
        cpu    = 200
        memory = 128
      }
    }
  }

  group "postgres" {
    constraint {
      attribute = "${meta.role}"
      value     = "data"
    }
    network {
      port "db" {
        to = 5432
      }
    }
    service {
      name     = "postgres"
      port     = "db"
      provider = "nomad"
      check {
        type     = "tcp"
        interval = "5s"
        timeout  = "2s"
      }
    }
    task "postgres" {
      driver = "docker"
      config {
        image = "postgres:17"
        ports = ["db"]
      }
      env {
        POSTGRES_USER     = "app"
        POSTGRES_PASSWORD = "app"
        POSTGRES_DB       = "disputes"
      }
      resources {
        cpu    = 500
        memory = 512
      }
    }
  }
}
