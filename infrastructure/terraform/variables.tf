variable "ssh_key_name" {
  description = "Name of an existing EC2 key pair used for SSH access."
  type        = string
  default     = null
}

variable "project_name" {
  description = "Name used for resource names and the Project tag."
  type        = string
  default     = "simplified-distributed-kv"
}

variable "project_tags" {
  description = "Additional tags applied to project resources."
  type        = map(string)
  default     = {}
}
