# section-management

Manage SIS Sections lets instructors and TAs add more SIS sections to a single Canvas course site, or remove sections they added earlier. They can also choose, per section, whether students on that section's waitlist are added to the course.

- Only instructors and TAs can use the tool. Students, observers, librarians and designers are refused.
- The tool lists the sections of other courses the user teaches (as a teacher or TA), grouped by term. Adding a section crosslists it into the current course. Removing it de-crosslists it, which moves it back to its original course. A course's default SIS section can't be removed.
- Waitlist settings are read from and saved to the SIS through Boomi. Waitlist changes show up in the course within two hours.

## How the tool calls Canvas

The tool uses two kinds of Canvas access.

**The user's own token, for reading.** When a user launches the tool for the first time, Canvas asks them to authorize it. The tool then reads with their own access, so it only sees the courses and sections they can see.

| Call | Used for |
| --- | --- |
| `GET /api/v1/courses/:id` | The current course and its term |
| `GET /api/v1/users/:user_id/courses` | The courses the user teaches as a teacher or TA |
| `GET /api/v1/courses/:course_id/sections` | The sections in each of those courses |

**A service account's token, for term SIS IDs and crosslisting.** Canvas only shows a term's SIS ID to users who can read SIS data on the root account, and instructors and TAs can't always crosslist sections themselves. So these calls use the token of a service account with a limited role.

| Call | Used for | Permissions it needs |
| --- | --- | --- |
| `GET /api/v1/accounts/self/terms` | The SIS ID of each course's term, which the tool uses to group and filter sections by term | SIS Data - read |
| `POST /api/v1/sections/:id/crosslist/:new_course_id` | Adding a section to the course | Course Sections - edit, Courses - manage / update |
| `DELETE /api/v1/sections/:id/crosslist` | Removing a section from the course | Course Sections - edit, Courses - manage / update |

An error from these calls, a 401 included, never sends the user back through authorization, because the user's own token isn't the problem. A failed crosslist call is reported as a failed change for that section.

## Canvas setup

### LTI developer key

1. In the root account, go to Admin > Developer Keys and add an **LTI Key**.
2. Set the configuration method to **Enter URL** and point it at the tool's `/config.json` (the base URL, then `/section-management/config.json`). The tool builds this config itself, including the launch, login and public JWK URLs.
3. Turn the key on, then add the tool to the account with the key's client ID.

### API developer key

1. In Admin > Developer Keys, add an **API Key**.
2. **Redirect URIs:** the tool's base URL followed by `/section-management/canvas/oauth2/callback/canvas-api`.
3. Turn on **Enforce Scopes**, then turn on only these:
   - `GET /api/v1/courses/:id`
   - `GET /api/v1/users/:user_id/courses`
   - `GET /api/v1/courses/:course_id/sections`
4. Turn on **Allow Include Parameters**. The tool asks for each course's term with `include[]=term`, and Canvas drops that from scoped tokens without this setting.
5. Turn the key on. Its client ID and secret go in the tool's API client properties (see [Configuration](#configuration)).

### Service account

1. **Create the account role.** In the root account, go to Admin > Permissions, open the **Account Roles** tab and add a role, for example `Section Management Service`.

   This has to be an account role, not a course role. An account role lets the service account read terms and crosslist in any course in the account without being enrolled.

   Turn every permission off, then turn on only these:

   | Permission | Where it is | Key |
   | --- | --- | --- |
   | Course Sections - edit | Manage Course Sections | `manage_sections_edit` |
   | Courses - manage / update | Manage Courses | `manage_courses_admin` |
   | SIS Data - read | SIS Data | `read_sis` |

   In each group, leave the other permissions off. Listing terms needs no permission of its own, because Canvas lets any account admin do it.
2. **Create the user.** Add a user who isn't enrolled in any course, and add them as an admin of the root account with the new role.
3. **Create the token.** If the root account limits personal access token creation to admins, the service account can't create its own token, and the Canvas UI has no button for creating one for another user. Use the API instead:
   1. As yourself, run `POST /api/v1/users/:service_user_id/tokens` with `token[purpose]` set and no `token[expires_at]`. Copy the token from the response (`token` or `visible_token`), because Canvas never shows it again.
   2. Canvas creates tokens made for another user as pending. Act as the service user, go to Account > Settings, and select **Activate** on the token.
4. **Store the token** as a secret and provide it to the tool as `canvas.crosslistToken`.

## Database

The tool needs these tables in its database:

- **Spring Session tables** (`SPRING_SESSION` and `SPRING_SESSION_ATTRIBUTES`), because sessions are stored in the database. The `dev` profile creates them on startup. Anywhere else, create them from Spring Session's `schema-mysql.sql`.
- **`oauth2_authorized_client`**, which stores each user's Canvas token. Nothing creates it automatically, so create it from Spring Security's `oauth2-client-schema.sql` (in `spring-security-oauth2-client`).

## Configuration

The tool reads these properties. Provide the sensitive ones from secrets.

| Property | What it is | Secret |
| --- | --- | --- |
| `context.path` | The context path, `/section-management` | |
| `baseUrl` | The tool's base URL | |
| `canvas.baseUrl` | Canvas's base URL, for LTI and OAuth | |
| `canvas.apiUrl` | Canvas's API URL, ending in `/api/v1` | |
| `db.url`, `db.user`, `db.pass` | The MySQL database | Yes |
| `lti.clientId` | The LTI developer key's client ID | Yes |
| `privateKey` | The tool's RSA private key (PKCS#8 PEM), used to sign messages to Canvas. Use a different key in each environment. | Yes |
| `api.clientId`, `api.clientSecret` | The API developer key's client ID and secret | Yes |
| `canvas.crosslistToken` | The service account's token | Yes |
| `boomi.apiUrl` | The Boomi API URL | |
| `boomi.apiToken` | The Boomi API token | Yes |
| `spring_profiles_active` | The Spring profile (`dev` creates the session tables) | |
