# SSA-CMS: backend

Spring Boot API for students, agents, commissions and users. Needs Java 21 and Docker Desktop.

```
docker compose up -d           # start the database
.\mvnw.cmd spring-boot:run     # start on http://127.0.0.1:8080
.\mvnw.cmd test                # run the tests (Docker must be running)
```

The first visit to the frontend asks you to choose the admin username and password.

## Commission rules

- Enrolling a student who has an agent and a fee creates a pending commission: fee x agent rate.
- The fee, agent and rate are copied, so later changes to the agent do not affect it.
- A commission goes from pending to approved to paid. Only admins can change commissions.
- If a student leaves Enrolled or Completed, an unpaid commission is cancelled. A paid one is kept.
- A student can have only one commission that is not cancelled.

## Data

Data is stored in PostgreSQL, in the Docker volume `ssa-client-backend_postgres-data`, on port 5433 of this computer.
`docker compose stop` keeps the data. `docker compose down -v` deletes it.
Tables are created by the scripts in `src/main/resources/db/migration`. To change a table, add a file with the next version number
and never edit one that has already run.

## Settings (environment variables)

| Name | Default | Use |
| --- | --- | --- |
| `PORT` | `8080` | Port |
| `SERVER_ADDRESS` | `127.0.0.1` | Set to `0.0.0.0` to accept other computers |
| `COOKIE_SECURE` | `false` | Set to `true` when using HTTPS |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | database in `compose.yaml` | Database connection |
