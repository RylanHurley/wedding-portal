# Wedding Portal

[![CI](https://github.com/RylanHurley/wedding-portal/actions/workflows/ci.yml/badge.svg)](https://github.com/RylanHurley/wedding-portal/actions/workflows/ci.yml)

A client portal for a wedding planner. The planner runs every wedding from one place, and each couple gets a private space of their own.

**Status:** in progress. Sign-in, weddings, to-dos, private notes, documents, files and search work. The couple's page has a countdown, their to-dos, documents, pictures, links and payments. Going live comes next.

## Who can see what

- **The planner** is one Google account, set in the server's settings. She creates weddings and sees all of them.
- **Clients** sign in with Google and type their wedding's join code. Joining shows them nothing until the planner gives them a role: couple, parent or wedding party.
- **Every wedding page checks membership in the database.** Changing the id in a link gives the same "not available" page as a wedding that doesn't exist.
- **New pages are locked by default** until someone decides who may open them.
- **Join codes** are random, can be replaced at any time, and lock an account for an hour after ten wrong guesses.
- **Documents** stay private until published. While the planner edits a draft, clients keep seeing the last published version. An agreement belongs to the exact version someone read.
- **Files** start as the planner's only. The type is read from the file's contents, and only pictures and PDFs open in the browser. Anything else can only be downloaded, so an uploaded web page can't run.
- **Private notes** never appear on any client page.

[`BreakInTest`](src/test/java/com/rylanhurley/weddingportal/BreakInTest.java), [`PlannerWorkTest`](src/test/java/com/rylanhurley/weddingportal/PlannerWorkTest.java) and [`FileTest`](src/test/java/com/rylanhurley/weddingportal/FileTest.java) try to get around each of these rules.

## Built with

Java 21, Spring Boot, Spring Security (Google sign-in), PostgreSQL, Flyway, Thymeleaf. Every pull request runs the full test suite against a real PostgreSQL, plus CodeQL security scanning.

## Run it

You need Java 21. The database starts by itself.

```
./mvnw spring-boot:test-run    # then open http://localhost:8080/dev-login
./mvnw verify                  # run every test
```

The local version uses made-up people and skips Google. That code lives with the tests and is never part of the real site.
