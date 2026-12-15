#!/usr/bin/env bash

ensure_docker_path() {
  local dir
  for dir in /Applications/Docker.app/Contents/Resources/bin /opt/homebrew/bin /usr/local/bin; do
    if [[ -d "$dir" && ":${PATH}:" != *":${dir}:"* ]]; then
      export PATH="${dir}:${PATH}"
    fi
  done
}

load_dotenv() {
  local env_file="${1:-.env}"
  [[ -f "$env_file" ]] || return 0
  local line key val
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line%$'\r'}"
    [[ "$line" =~ ^[[:space:]]*($|#) ]] && continue
    [[ "$line" == *=* ]] || continue
    key="${line%%=*}"
    val="${line#*=}"
    key="${key#"${key%%[![:space:]]*}"}"
    key="${key%"${key##*[![:space:]]}"}"
    [[ "$key" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || continue
    [[ -n "${!key+x}" ]] && continue
    if [[ "$val" =~ ^\"(.*)\"$ ]]; then
      val="${BASH_REMATCH[1]}"
    elif [[ "$val" =~ ^\'(.*)\'$ ]]; then
      val="${BASH_REMATCH[1]}"
    fi
    val="${val//\$\{HOME\}/$HOME}"
    val="${val//\$HOME/$HOME}"
    if [[ "$val" == "~/"* ]]; then
      val="${HOME}/${val#\~/}"
    elif [[ "$val" == "~" ]]; then
      val="$HOME"
    fi
    export "${key}=${val}"
  done < "$env_file"
}

resolve_docker_host() {
  ensure_docker_path
  if [[ -n "${DOCKER_HOST:-}" && "${DOCKER_HOST}" == unix://* ]]; then
    local sock_path="${DOCKER_HOST#unix://}"
    if [[ ! -S "$sock_path" && -S "$HOME/.docker/run/docker.sock" ]]; then
      export DOCKER_HOST="unix://$HOME/.docker/run/docker.sock"
    fi
  elif [[ -z "${DOCKER_HOST:-}" && ! -S "/var/run/docker.sock" && -S "$HOME/.docker/run/docker.sock" ]]; then
    export DOCKER_HOST="unix://$HOME/.docker/run/docker.sock"
  fi
}

resolve_node26() {
  local current_node_major
  current_node_major="$(node -p 'process.versions.node.split(".")[0]' 2>/dev/null || echo 0)"
  if [[ "$current_node_major" -lt 26 && -x "/opt/homebrew/bin/node" ]]; then
    export PATH="/opt/homebrew/bin:$PATH"
    current_node_major="$(node -p 'process.versions.node.split(".")[0]' 2>/dev/null || echo 0)"
  fi
  if [[ "$current_node_major" -lt 26 ]]; then
    printf 'FAIL: Node 26+ is required (found major version %s)\n' "$current_node_major" >&2
    exit 1
  fi
}
