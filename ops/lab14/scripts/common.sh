# Sourced by the node scripts. Prints this VM's reachable IPv4 (lima0 if present, else the default route).
node_ip() {
  local ip
  ip=$(ip -4 -o addr show lima0 2>/dev/null | awk '{print $4}' | cut -d/ -f1 | head -1)
  [ -n "$ip" ] || ip=$(ip -4 route get 1.1.1.1 | awk '{for(i=1;i<=NF;i++) if($i=="src") print $(i+1)}')
  echo "$ip"
}
node_iface() { ip -4 -o addr show lima0 >/dev/null 2>&1 && echo lima0 || ip -4 route get 1.1.1.1 | awk '{for(i=1;i<=NF;i++) if($i=="dev") print $(i+1)}'; }
