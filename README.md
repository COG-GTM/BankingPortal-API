# Banking Portal Rest API Using Spring Boot & Spring Security

## Fork and Star ⭐ Github Repo For New Feature Update

[![GitHub Repo](https://img.shields.io/badge/GitHub-UI%20Repo-blue.svg?style=flat-square)](https://github.com/abhi9720/BankingPortal-UI)
[![GitHub Repo](https://img.shields.io/badge/GitHub-API%20Repo-blue.svg?style=flat-square)](https://github.com/abhi9720/BankingPortal-API)

## API Documentation

- [https://github.com/abhi9720/BankingPortal-API/wiki](https://github.com/abhi9720/BankingPortal-API/wiki)

## Banking Portal UI

- [https://github.com/abhi9720/BankingPortal-UI](https://github.com/abhi9720/BankingPortal-UI)

![image](https://github.com/abhi9720/BankingPortal-API/assets/68281476/237694d9-6e8d-48e8-a7a2-982b9f8ca671)

***

The Banking Portal API provides a set of endpoints for managing user accounts, fund transfers, and transactions. This project aims to facilitate secure and efficient banking operations for users.

## Features

- User Registration: Users can register by providing their details, such as name, email, address, and phone number.
- PIN Management: Users can create and update their PINs for added security.
- Cash Deposit and Withdrawal: Users can deposit and withdraw cash from their accounts.
- Fund Transfer: Users can transfer funds to other accounts within the system.
- Transaction History: Users can view their transaction history.

## Technologies Used

- **Java 21** (Temurin/OpenJDK 21)
- **Spring Boot 3.3.1** — Web, Security, Data JPA, Validation, Mail, Cache, Data Redis, Actuator
- **MySQL 8** (via `mysql-connector-j`) for persistence
- **Redis 7** for caching and idempotency support
- **JWT** authentication using **jjwt 0.12.x**
- **MapStruct** and **Lombok** for DTO mapping and boilerplate reduction
- **springdoc-openapi** for API documentation
- **Maven** (with the included Maven Wrapper `./mvnw`) for builds

![image](https://github.com/abhi9720/BankingPortal-API/assets/68281476/31896d20-16d9-4fe1-a534-0490841de4b9)
![image](https://github.com/abhi9720/BankingPortal-API/assets/68281476/c09bc4ac-c0ca-4f7c-9c6e-8eb9818eb35b)
![image](https://github.com/abhi9720/BankingPortal-API/assets/68281476/78c75fff-e8a8-49c6-9897-34b08b2c9308)
![image](https://github.com/abhi9720/BankingPortal-API/assets/68281476/3647613e-1d6e-4bc4-98b6-2da5648659f9)
![image](https://github.com/abhi9720/BankingPortal-API/assets/68281476/8a5c0b00-776b-444e-bc24-36fc6bfe4c41)
![image](https://github.com/abhi9720/BankingPortal-API/assets/68281476/b56a7167-6a3a-49a0-8b8a-8a4e3e71a383)
![image](https://github.com/abhi9720/BankingPortal-API/assets/68281476/b5c86e65-cbe8-400a-afeb-895846601da7)

## TODO

- UI Fix for Dashboard Charts
- Pagination in table
- Save JWT Token in db and remove on logout
- Email trigger on account login
- Send Bank Statement on Email

## Prerequisites

- **JDK 21** (the project targets Java 21)
- **Maven** — the repository ships with the Maven Wrapper (`./mvnw`), so a local Maven install is optional
- **MySQL 8** running and reachable (default database `bankingapp`)
- **Redis 7** running and reachable (used for caching and idempotency)

A `docker/docker-compose.yml` file is provided to start MySQL and Redis locally:

```sh
docker compose -f docker/docker-compose.yml up -d
```

## Installation and Setup

1. Clone the repository: `git clone https://github.com/yourusername/banking-portal-api.git`
2. Navigate to the project folder: `cd BankingPortal-API`
3. Start MySQL and Redis (see [Prerequisites](#prerequisites)), for example with `docker compose -f docker/docker-compose.yml up -d`.
4. Configure the app: copy `src/main/resources/application.properties.sample` to `src/main/resources/application.properties` and update the datasource, JWT, mail, and Redis properties as needed.
5. Build and run the project with the Maven Wrapper:

   ```sh
   ./mvnw spring-boot:run
   ```

   On Windows use `mvnw.cmd spring-boot:run`.

### Running with Docker

Build the application JAR and package it into a container image (the `Dockerfile` uses an Eclipse Temurin 21 base image):

```sh
./mvnw clean package
docker build -t bankingportal-api .
docker run -p 8080:8080 bankingportal-api
```

## Public-site BFF (demo)

Public, unauthenticated endpoints for a fictional public-site demo (fictional data only):

- `GET /api/site/home?segmento=varejo|prime|empresas`: banners, shortcuts, top offers, reference rates.
- `GET /api/site/simulador?modalidade=pessoal|consignado|veiculo&valor=<R$>&prazo=<meses>`: Price-table credit simulation with IOF.
- `GET /api/site/banners/{id}/texto-legal`: a banner's legal text (`text/plain`).

Responses carry `X-Db-Queries` and `Server-Timing`. `site.cache.responses.enabled=false` turns off the home and simulation response caches. Benchmark a running app with `python3 scripts/site_bff_bench.py -n 400 -c 8 --json out.json`.

## Screenshots

![project](https://github.com/abhi9720/BankingPortal-API/assets/68281476/45bca1e0-0af2-4d63-a8d0-efd7b67df6bf)

## Error Handling

The API implements global exception handling for common error scenarios, such as account not found, unauthorized access, and insufficient balance.

## How to Contribute

We welcome and encourage developers to contribute to the project and help us make it even better. If you are interested in contributing, follow these steps:

👉🏻**Fork the Repository**: Click on the "Fork" button on the top right corner of the GitHub repository page. This will create a copy of the repository in your GitHub account.

👉🏻**Clone the Forked Repository**: Open your terminal or command prompt and use the following command to clone the repository to your local machine:

   ```sh
   git clone https://github.com/your-username/BankingPortal-API.git
   ```

   Replace `your-username` with your GitHub username.

👉🏻**Create a New Branch**: Move into the project directory using `cd BankingPortal-API` and create a new branch for your changes:

   ```sh
   git checkout -b feature/your-new-feature
   ```

   Replace `your-new-feature` with a descriptive name for your contribution.

👉🏻**Make Changes**: Now, make the desired changes to the codebase using your favorite code editor.

👉🏻**Commit Changes**: After making the changes, save your work and commit the changes with a meaningful commit message:

   ```sh
   git add .
   git commit -m "Add your commit message here"
   ```

👉🏻**Push Changes**: Push your changes to your forked repository:

   ```sh
   git push origin feature/your-new-feature
   ```

👉🏻**Create a Pull Request**: Go to your forked repository on GitHub, and you'll see a "Compare & Pull Request" button. Click on it to create a new pull request.

👉🏻**Wait for Review**: Your pull request will be reviewed by the project maintainers. Make any necessary changes based on their feedback.

**👏🏻👏🏻 Congratulations! 🎉🎊** Your contribution has been accepted and merged into the main repository. You are now a contributor to the project.
