# CampusFind

CampusFind is a college lost-and-found web application. Students can report lost or found property, search campus listings, suggest possible matches, submit ownership evidence, and follow claim notifications. Administrators can review student identity, claims, and abuse reports.

**Live application:** <https://campusfind-hgvx.onrender.com>

## Features

- Student registration with email one-time-code verification and a student identity review status.
- Lost/found reports with categories, campus locations, descriptions, and listing photos.
- Search with filters, sorting, and pagination.
- A Java matching score based on category, location, and shared meaningful words.
- Claims with private evidence, reviewer decisions, and a handover confirmation step.
- Student activity and notifications; administrator review tools.
- Session authentication enforced by the Java API, with private files checked on the server.
- Responsive HTML/CSS/JavaScript pages, static SEO resources, and a JSON health endpoint.

## Technologies

- Java 21 and the JDK embedded `HttpServer`; no Spring or frontend framework.
- HTML, CSS, and vanilla JavaScript.
- Maven for the Docker build; PostgreSQL JDBC 42.7.4 for Neon connectivity.
- PostgreSQL/Neon for production JSON snapshots and private image bytes; Cloudinary for public listing photos.
- Docker and Render for the single-service production deployment.

The application also retains local JSON-file repositories and local storage implementations for development and fallback. Production behavior is configured through environment variables; `.env.example` is a reference file and contains no production secrets.

## Run locally on Windows

Install a JDK 21 or newer and open PowerShell in the project directory:

```powershell
.\run.bat
```

The script compiles the Java source and starts the file-backed development server at <http://localhost:8080>. This quick-start uses the local JSON path; it does not configure Neon or a JDBC runtime classpath. Do not copy real production environment values into source files or commit them.

Run the repository's standalone regression suite with:

```powershell
.\run-tests.bat
```

For the Maven build used by Docker:

```powershell
mvn -DskipTests package
```

`run-tests.bat` is the project-specific test runner. It compiles the tests and invokes `com.campusfind.CampusFindTestMain`, which also runs PostgreSQL URL parsing checks. The test runner does not contact a live database.

## Application layout

```text
src/com/campusfind/       Java entry point and config, model, repository,
                          service, server, exception, and utility packages
public/                   Browser application and static SEO assets
db/schema.sql             Relational domain schema
test/                     Standalone Java regression and URL parsing checks
Dockerfile                Multi-stage Java 21 container build
render.yaml               Single Render web service configuration
pom.xml                   Java, PostgreSQL JDBC, and test dependencies
data/, uploads/           Runtime data and upload paths; not source-controlled
```

See [PROJECT_EXPLANATION.md](PROJECT_EXPLANATION.md) for the architecture and execution flow, [JAVA_CONCEPTS.md](JAVA_CONCEPTS.md) for concepts demonstrated by the implementation, [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) for the SQL and runtime persistence model, [VIVA_PREPARATION.md](VIVA_PREPARATION.md) for presentation questions, and [PROJECT_REPORT.md](PROJECT_REPORT.md) for the academic report.

## Deployment

The existing Docker image runs the browser frontend and Core Java backend in one Render web service. `render.yaml` configures the service, health path, and environment-variable names. Production requires account configuration for the database, administrative account, email provider, and image storage. Set secret values only in Render's environment settings; never put them in Git or in this README.
