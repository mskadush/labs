# Lab 14 aggressor on Nomad (stress-ng). Mode comes from the run script:
#   6: cores=0, cpu=4000, hard_limit=false   shares only
#   7: cores=0, cpu=<1.5 cores in MHz>, hard_limit=true   CFS quota
#   8: cores=4, cpu=0   exclusive cores
variable "args" {
  type    = list(string)
  default = ["--cpu", "4", "--timeout", "6m"]
}
variable "cores" {
  type    = number
  default = 0
}
variable "cpu" {
  type    = number
  default = 4000
}
variable "hard_limit" {
  type    = bool
  default = false
}

job "aggressor" {
  datacenters = ["dc1"]
  type        = "batch"

  group "stress" {
    task "stress-ng" {
      driver = "docker"
      config {
        image          = "colinianking/stress-ng:latest"
        args           = var.args
        cpu_hard_limit = var.hard_limit
      }
      resources {
        cores  = var.cores
        cpu    = var.cpu
        memory = 3072
      }
    }
  }
}
