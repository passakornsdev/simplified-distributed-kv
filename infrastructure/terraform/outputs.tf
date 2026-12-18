output "public_ip" {
  description = "Elastic IP address associated with the EC2 instance."
  value       = aws_eip.main.public_ip
}

output "instance_id" {
  description = "ID of the EC2 instance."
  value       = aws_instance.main.id
}

output "ssh_connection" {
  description = "SSH connection command; the private key must correspond to ssh_key_name."
  value       = var.ssh_key_name == null ? "ssh ec2-user@${aws_eip.main.public_ip}" : "ssh -i <private-key.pem> ec2-user@${aws_eip.main.public_ip}"
}
