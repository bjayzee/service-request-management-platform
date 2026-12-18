# AI usage disclosure

This project was built with substantial help from an AI coding assistant.

## Tool

* **Claude Code** (Anthropic's agentic coding tool) using the **Claude Opus 5.5** model, run in a terminal
  session against this repository.

## What the AI did

Working from the written specification (the implementation reference for the platform) and follow-up
instructions given during the session, the assistant:

* designed the module structure, database schema and API, and wrote the Flyway migrations;
* wrote the application code: security and JWT handling, request lifecycle and assignment, audit history,
  dashboard, administrator onboarding, and category administration;
* wrote the automated tests (unit, web slice, persistence and integration) and the Postman collection;
* wrote the Dockerfile, Docker Compose file, CI workflow and Render blueprint;
* wrote the documentation in `README.md` and `docs/`;
* ran the build, the test suite, the Docker Compose stack and API smoke tests locally, and fixed the defects
  those runs found. For example, it found and fixed a 500 response on invalid paging parameters and a missing
  schema in the OpenAPI document.

## What the developer did

* Provided the specification and set the scope and priorities, including features added during development
  (administrator invitations, promotion and deactivation, and category administration with audit history).
* Directed the work through the session and made decisions where the specification left choices open.

> **Author to complete before submission:** describe your own review and verification of the code (for example,
> which parts you reviewed line by line, what you tested manually, and anything you changed yourself). Only you
> can state this accurately.

## Verification

The figures in [TESTING.md](TESTING.md) come from real runs of `./mvnw verify` and newman against the running
application, not from estimates. AI-generated code can contain subtle mistakes, so the security-relevant parts
(authentication, authorization, ownership filtering and token handling) deserve focused human review.
