# Read-only BrowserStack Test Management connection

This connects BrowserStack Test Management to this chat **indirectly** using an intentionally manual GitHub Actions workflow and the existing GitHub connector. It is not a native authenticated BrowserStack ChatGPT connection.

BrowserStack supports read-only authenticated REST APIs for project listing and test-case listing. The repository already contains the GitHub Actions secrets `BROWSERSTACK_USERNAME` and `BROWSERSTACK_ACCESS_KEY`. Those Automate credentials must also be authorized for Test Management; API access is subject to BrowserStack RBAC.

## How to run

1. Review and merge this PR to `main`.
2. In GitHub Actions, open **BrowserStack Test Management read-only inventory** → **Run workflow** → `main`.
3. Provide ChatGPT the resulting workflow URL; it can use the GitHub connector to read its status and short-lived inventory artifact.
4. Compare returned stable source IDs and counts to the GitHub CSV catalogue. Record missing, duplicate and unexpected cases without reporting a test-execution PASS.

The job can only run on **manual `workflow_dispatch`**; it does not start BrowserStack Automate browser sessions or change cases. It uses only `GET /api/v2/projects` and `GET /api/v2/projects/{project_id}/test-cases?minify=true`. It finds the single matching **Fraud Rule Engine** project and outputs counts and identifiers/titles of GitHub-based cases. It avoids raw API payloads, credentials, internal cookies, test steps and attachments. If more than one matching project exists, the job fails rather than silently reading the wrong one.

The inventory artifact is available only through the private repository's authorized GitHub access and is retained for **one day**. GitHub job output includes totals, never raw API responses.

**Safety:** Do not paste BrowserStack credentials into this chat. If the workflow returns HTTP 401/403, check whether the existing Actions secrets have Test Management API access; use BrowserStack User Settings to rotate or provision them if needed. Never expose secrets in workflow logs. The intended BrowserStack web UI project is `4364577`, but that numeric UI ID is not assumed to be the API's `PR-n` identifier.

**Scope:** The workflow verifies imported case existence and duplicates, not steps, expected results, historical execution status or BrowserStack Automate session outcomes.

Official references:
- https://www.browserstack.com/docs/test-management/api-reference/projects
- https://www.browserstack.com/docs/test-management/api-reference/test-cases
- https://www.browserstack.com/docs/test-management/api-reference/authentication
