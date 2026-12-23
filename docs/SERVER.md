# Server and dashboard

`server/` receives usage statistics from the app, offers templates to it, and answers the dashboard. `admin/` is the
dashboard, a React page the server delivers itself. The app works completely without either: it only goes online when
it was built with a server address, and it only reports when its user agreed.

- Node.js 22.13 or newer, TypeScript, Fastify, and the SQLite database built into Node. No other service is needed.
- One process, one database file. Enough for many thousands of users; it is not made for several servers at once.

## Develop

```
cd server && npm ci && npm test
PUBLIC_URL=http://localhost:5173 npm run dev

cd admin && npm ci && npm run dev        # http://localhost:5173, passes /api on to the server
```

Create an account for yourself: `cd server && npm run build && DATABASE=data/doodleflow.db npm run admin -- add <name>`.

Browser tests run against the real server with an empty database:

```
cd server && npm run build
cd ../admin && npm run build && npx playwright install chromium && npm test
```

Check the Android client against a running server with a new database:

```
DOODLEFLOW_TEST_SERVER=http://127.0.0.1:4310 ./gradlew :core:data:testDebugUnitTest --tests '*RealServerTest'
```

## What the app sends

Nothing until the user agrees to *Share usage statistics*; the switch in Settings withdraws that and deletes
everything the installation ever sent. After that, per installation: a random ID, app and Android version, language, token balance, and
these events with their time:

| Event | With |
|---|---|
| `open` | |
| `generation` | template or photo, style, complexity, quality, result, tokens, number of strokes, duration |
| `canvas` | number of strokes |

Never the photo, the drawing, a name, or an identifier of the phone. The server does not store IP addresses; it uses
them in memory to limit the number of requests. The log of a web server in front of it is up to that web server.

Apart from that, an app that sells Premium sends the receipt of a purchase to the server to have it checked, whether or
not statistics are shared. It has the product, the time and Myket's number of the purchase, and is not linked to an
installation or its statistics.

A "user" in the dashboard is therefore an installation. Installing the app again makes a new one.

## Requests of the app

| Request | Meaning |
|---|---|
| `POST /v1/usage` | Report. `Authorization: Bearer <installation id>.<secret>`; both are random UUIDs made by the app. The first report registers the pair. Events with a known ID are ignored, so repeating a report is safe. |
| `DELETE /v1/usage` | Delete the installation and all its events. Same header. |
| `POST /v1/purchases` | `{receipt, signature}` as they came from Myket. 204: Premium runs. 402: it ended, was refunded, or is not genuine. 503: the server has no key. |
| `GET /v1/templates` | The published templates in the format of `templates.txt`, with an `ETag`. |
| `GET /v1/health` | For monitoring. |

The schema of a report is `reportSchema` in `server/src/usage.ts`.

## Security

- Accounts are only created on the server's command line. Passwords are stored as salted scrypt hashes, 12 characters at least.
- A session is a random token in a `__Host-` cookie (`HttpOnly`, `Secure`, `SameSite=Strict`), valid for 12 hours. The
  database has only its hash. Changing a password ends all sessions of the account.
- Ten attempts to sign in per 15 minutes and address.
- Every `/api` route except signing in and out sits behind one check for a session. Everything that changes data also needs the role `admin`;
  a `viewer` can only look. The dashboard hides what a viewer cannot do, but the server decides.
- Changes are only accepted from the address in `PUBLIC_URL`.
- Uploaded SVG files are turned into strokes in the browser. Only numbers reach the server, and it checks each of them.

What it cannot do: anybody can take the app apart and send invented statistics, as with every app that has no user
accounts. Request limits keep that small, and an admin can delete such an installation, but do not base payments on
these numbers. The token balance belongs to the phone and is only reported here.
The *Premium* page is different: a purchase is only listed with a valid signature of Myket.

## Database

`server/src/database.ts` has the schema as a list of migrations; append to it, never edit an entry that was released.
Templates that ship with the app are added on the first start. Later starts add only templates that are new in
`templates.txt`; what was edited or deleted in the dashboard stays that way.
