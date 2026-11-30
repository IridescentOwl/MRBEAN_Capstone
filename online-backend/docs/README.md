# MRBEAN online backend — documentation

Written 2026-10-26 from the code in `src/main/java/com/mrbean/backend/**`, the scripts in `scripts/`, the tests in `src/test/**` and the configuration in `src/main/resources/application.yml`. Where a statement here and the code disagree, the code wins; please fix the document.

## Read in this order

| # | Document | What it answers |
|---|---|---|
| 1 | [architecture.md](architecture.md) | What the server is for, its parts, and how one record travels from a phone to a rescuer |
| 2 | [operations.md](operations.md) | How to install, configure, start, stop, reset and troubleshoot it on the laptop |
| 3 | [demo-guide.md](demo-guide.md) | The server side of the live demo, step by step |
| 4 | [api-reference.md](api-reference.md) | Every endpoint: who may call it, request, response, error codes |
| 5 | [data-model.md](data-model.md) | What the phone uploads and every MongoDB collection, field by field |
| 6 | [security.md](security.md) | Keys, login tokens, roles, upload token, threats handled and not handled |
| 7 | [testing.md](testing.md) | The 30 automated tests, what each proves, how to run them |
| 8 | [decisions.md](decisions.md) | Every design decision with its reason and status |
| 9 | [backend-plan.md](backend-plan.md) | The original plan (2026-10-24) and the implementation record with checkpoint results |

## Related documents in the mesh engine

The phones run the **mesh engine** (`F:\projects\capstone\mrbean\mesh_engine`). The server reuses the engine's own code for decoding, signature checks, decryption, receipts and grants, so these engine documents describe the other half of every exchange:

| Engine document | Why you need it here |
|---|---|
| `mesh_engine/docs/system-architecture.md` | The whole system: engine + app + server, and the key model |
| `mesh_engine/docs/engine-api.md` | `MeshApi`, the app-side API that calls this server (login, `identity()`, `importGrant`) |
| `mesh_engine/docs/delivery-gateway.md` | The engine side of the upload contract (probes, batches, receipts) |
| `mesh_engine/docs/demo-guide.md` | The full demo including the phones |
| `mesh_engine/docs/decisions.md` | Engine decisions, including "SOS without open/close or text" |

Note: the `mesh_engine` folder inside this repository (`MRBEAN_Capstone/mesh_engine`) is a copy taken on 2026-10-24 and does not yet contain `system-architecture.md`, `engine-api.md`, `server-data-model.md` or `demo-guide.md`. Use the working engine repository at `F:\projects\capstone\mrbean\mesh_engine` until the copy is refreshed.

## One-paragraph summary

The backend is a Spring Boot 3.5 service with MongoDB. Phones never log in to upload: whenever any phone reaches the internet, its mesh engine first checks that this is the real MRBEAN server (a signed health reply) and then uploads every record it carries — its own and those relayed for other survivors — in binary batches of up to 8. The server verifies each record's signature, stores it once by record ID, returns a signed receipt, and then decrypts it into readable survivor data. People use a separate JSON API: anyone can register (always as a survivor), an admin promotes rescuers, and rescuers read the survivor list, SOS queue, heatmap and statistics, and download a sealed key that lets their phone decrypt mesh data offline. Survivors can read nothing from the server.
