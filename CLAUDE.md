# Rule: only touch SSA-CMS

This computer has other projects with similar names. **Never touch anything that belongs to another project.**
Do not edit, move, delete, stop, start, restart, rebuild, deploy or push it, even if the name contains "ssa".

## What belongs to this project (SSA-CMS)

| Type | Name |
| --- | --- |
| Folders | `Desktop\SSA Client Frontend`, `Desktop\SSA Client Backend` |
| GitHub | `ssasaleshub-dev/cms-frontend`, `ssasaleshub-dev/cms-backend` |
| Cloudflare | Worker `ssa-cms` |
| Docker | Only the Compose project `ssa-client-backend` |
| Ports | 5173 (frontend), 8080 (backend) |

Everything else is another project.

## Easy to confuse, and NOT this project

- Folders `Desktop\ssa backend` and `Desktop\ssa frontend`
- Docker Compose project `salescrm`, including `salescrm-postgresql-1` and its data
- Cloudflare Pages site `ssasaleshub`

## How to follow it

- Check the full name, folder or Compose project before changing anything. A similar name is not enough.
- Never run commands that affect all projects, such as `docker system prune`, `docker volume prune`,
  `docker stop $(docker ps -q)` or stopping every `java` or `node` process.
- Stop only processes and containers you started yourself. A port being busy is not a reason to stop what is using it.
- If it is not clear which project something belongs to, leave it alone and ask the user.
