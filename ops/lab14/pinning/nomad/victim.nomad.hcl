# Lab 14 victim on Nomad: web (static host port 8080) and its Postgres. Cores or MHz come from the run script.
variable "web_cores" {
  type    = number
  default = 0
}
variable "web_cpu" {
  type    = number
  default = 2000
}
variable "db_cores" {
  type    = number
  default = 0
}
variable "db_cpu" {
  type    = number
  default = 1000
}

job "victim" {
  datacenters = ["dc1"]

  group "postgres" {
    network {
      port "db" {
        static = 5432
      }
    }
    service {
      name     = "victim-postgres"
      port     = "db"
      provider = "nomad"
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
        cores  = var.db_cores
        cpu    = var.db_cpu
        memory = 1024
      }
    }
  }

  group "web" {
    network {
      port "http" {
        static = 8080
        to     = 8080
      }
    }
    task "web" {
      driver = "docker"
      config {
        image      = "lab14-web:1"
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
        {{ range nomadService "victim-postgres" }}DB_URL=jdbc:postgresql://{{ .Address }}:{{ .Port }}/disputes
        {{ end }}
        EOT
      }
      resources {
        cores  = var.web_cores
        cpu    = var.web_cpu
        memory = 1024
      }
    }
  }
}
