# 🏋️‍♂️ Gym Class Booking & Trainer Chat System

> A web application for gym class booking, 1-on-1 personal training sessions, and real-time communication between members and trainers.

[![Java](https://img.shields.io/badge/Java-Spring%20Boot-6DB33F?logo=springboot&logoColor=white)](#)
[![PostgreSQL](https://img.shields.io/badge/Database-PostgreSQL-336791?logo=postgresql&logoColor=white)](#)
[![WebSocket](https://img.shields.io/badge/Realtime-WebSocket%20%2F%20STOMP-black)](#)
[![TypeScript](https://img.shields.io/badge/Frontend-TypeScript%20%2B%20Vite-3178C6?logo=typescript&logoColor=white)](#)

---

## Overview

**Gym Class Booking & Trainer Chat System** is a web application designed to help gyms manage their core operations, including group class scheduling and booking, 1-on-1 personal training (PT) sessions, membership packages and simulated transactions, attendance tracking, reviews, and real-time communication between members and trainers throughout their training sessions.

The system follows a Layered Architecture organized by business domains, with a focus on maintainability, scalability, and practical use in small- to medium-sized gym environments.

## Key Features

### Guest

- View gym information and available class types.
- View trainer profiles and professional information.
- Register a new Member account.
- Account validation and duplicate email checking.

### Member

- **Authentication & Profile:** Log in, reset/change password, and manage personal profile information.
- **Membership Packages:** Browse available packages, purchase packages through simulated payments, and view active membership information.
- **Class Schedule:** Browse available gym classes and view personal schedules.
- **Group Class Booking:** Book available group classes and manage personal class bookings.
- **PT Booking:** Request 1-on-1 personal training sessions based on trainer availability.
- **Booking Management:** View and manage personal bookings, including supported cancellation operations.
- **Real-time Chat:** Communicate with assigned trainers through real-time messaging.
- **Reviews & Ratings:** Submit reviews and ratings for completed training sessions.
- **Notifications:** Receive and view system notifications related to bookings and other activities.

### Trainer

- **Profile Management:** Manage trainer profile and professional information.
- **Availability Management:** Create and manage available training time slots.
- **Group Class Management:** Manage assigned gym classes and their schedules.
- **PT Booking Management:** Review and accept or reject personal training requests.
- **Attendance Tracking:** Record member attendance for group classes and PT sessions.
- **Real-time Communication:** Communicate with members through the chat system.
- **Progress Tracking:** Create and manage private progress notes for assigned members.

### Admin

- **User Management:** Manage Member and Trainer accounts and account status.
- **Class Management:** Manage gym classes, class types, and schedules.
- **Room Management:** Manage training rooms and room information.
- **Membership Management:** Manage membership packages and member package information.
- **Transaction Management:** View and manage simulated payment transactions.
- **Review Moderation:** Manage and moderate member reviews.
- **Reports & Analytics:** View system statistics and operational analytics through the Admin dashboard.

## System Architecture

The system follows a **Layered Architecture**:

```
Presentation Layer  →  Controller Layer  →  Service Layer  →  Repository Layer  →  Database Layer
```

- **Controller**: Handles HTTP requests, validates input data, and delegates requests to the Service layer.
- **Service**: Implements core business logic such as booking, simulated payments, chat, notifications, and other business operations.
- **Repository**: Handles data access using Spring Data JPA.
- **DTO**: Transfers data between layers and helps prevent direct exposure of Entity objects.

The backend uses a **package-by-layer** structure (`config`, `controller`, `dto`, `entity`, `enums`, `exception`, `mapper`, `repository`, `security`, `service`, `specification`) covering the following business domains:

`auth` · `user` · `trainer` · `room` · `class` · `booking` · `membership` · `payment` · `attendance` · `review` · `progress` · `chat` · `notification` · `admin`

### Real-time Chat Architecture

The system uses **Spring WebSocket + STOMP** to enable real-time messaging between Members and Trainers, along with a notification mechanism to notify users when new messages are received.

## Screenshots

### Landing Page

![Landing Page](docs/screenshots/landing-page.png)

### Member

![Member](docs/screenshots/member-dashboard.png)

### Trainer

![Trainer](docs/screenshots/trainer-dashboard.png)

### Admin Dashboard

![Admin Dashboard](docs/screenshots/admin-dashboard.png)

### Real-time Chat

![Real-time Chat](docs/screenshots/chat.png)

## Reference Design

- [Figma Design](https://www.figma.com/design/l3bnjnSnigQO5LNHhPFgzY/Gym-Class-Booking---Trainer-Chat-System?node-id=2-1118&t=K3K3vGYPoEu0EWc7-1)

## UML & System Diagrams

- [Draw.io Link](https://drive.google.com/file/d/1z8dWa-pZpoLJ2EKvIMjTzN-pH0muALov/view?usp=sharing)

## Database Design

The database consists of 15 main entities:

`User` · `TrainerProfile` · `Room` · `ClassType` · `GymClass` · `TrainerTimeSlot` · `ClassBooking` · `PTBooking` · `Package` · `MemberPackage` · `Transaction` · `Review` · `ChatMessage` · `ProgressNote` · `Notification`

UML and ERD diagrams are available via the Draw.io link above, UI screenshots are stored under `docs/screenshots`, and the REST API specification is documented in `api-contract.md` and `postman_collection.json`.

### Business Status Flows

| Entity             | Status Flow                                                                  |
| ------------------ | ---------------------------------------------------------------------------- |
| Booking (Class/PT) | `Pending` → `Confirmed` → `Completed` / `Rejected` / `Cancelled` / `No-show` |
| GymClass           | `Scheduled` → `Full` → `Completed` / `Cancelled`                             |
| User Account       | `Pending` → `Active` → `Locked` / `Rejected`                                 |

## Technology Stack

| Component          | Technology                                 |
| ------------------ | ------------------------------------------ |
| Backend            | Java + Spring Boot                         |
| Real-time chat     | Spring WebSocket + STOMP                   |
| Database           | PostgreSQL                                 |
| Frontend           | TypeScript, HTML/CSS/Bootstrap             |
| Build tool (FE)    | Vite (Vanilla TypeScript)                  |
| Frontend Libraries | `@stomp/stompjs`, `sockjs-client`, `axios` |
| Build & VCS        | Maven, Git                                 |
| Local development  | Docker Compose for PostgreSQL and optional frontend |

## Getting Started

### Prerequisites

- **Java JDK 17+**
- **Node.js 20.19+ (20.x) or 22.12+**, if running Vite locally
- **npm**
- **Git**
- **Docker & Docker Compose** (recommended for PostgreSQL)

### Installation

#### 1. Clone the repository

```bash
git clone https://github.com/Minhhieu3012/gym-class-booking-system.git
cd gym-class-booking-system
```

#### 2. Start PostgreSQL

Start PostgreSQL with Docker Compose (the `postgres_data` volume is created automatically):

```bash
docker compose up -d postgres
```

Check the running containers:

```bash
docker compose ps
```

#### 3. Configure the backend

Open:

```text
src/main/resources/application.yaml
```

The backend defaults already match Compose. From the host, connect to port `5433`. Override the datasource settings if using a different database.

Example:

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5433/gym_booking_db
    username: postgres
    password: postgres
```

#### 4. Run the backend

Set `GYM_JWT_SECRET` to a randomly generated signing secret of at least 32 bytes, shared by all backend instances in the same environment. After upgrading from the bundled signing key, replace it and sign in again to obtain a new token.

For a fresh database, set `GYM_ADMIN_BOOTSTRAP_EMAIL` and `GYM_ADMIN_BOOTSTRAP_PASSWORD` before starting the backend to create the first administrator. Use a unique strong password and clear the variables after setup. Startup skips provisioning if an administrator already exists. Existing installations must rotate any password assigned by the old default seed.

Additional administrators are created by a signed-in administrator using `POST /auth/register-admin`.

From the project root directory:

**Windows:**

```bash
.\mvnw.cmd spring-boot:run
```

**Linux / macOS:**

```bash
./mvnw spring-boot:run
```

The backend API will be available at:

```text
http://localhost:8080
```

#### 5. Run the frontend

Run Vite locally in a new terminal:

```bash
cd frontend-app
npm ci
npm run dev
```

Alternatively, run the frontend service from the repository root:

```bash
docker compose up -d frontend
```

Both options normally serve the frontend at `http://localhost:5173` and use the backend at `http://localhost:8080`. Use one frontend option at a time.

Alternatively, to run PostgreSQL, the containerized Spring Boot backend (`Dockerfile`), and the frontend together via Docker Compose (with `GYM_JWT_SECRET` set in your environment or `.env`):

```bash
docker compose --profile full up -d --build
```

#### Demo data

For a portfolio demo on a dedicated database, add `demo` to `SPRING_PROFILES_ACTIVE` before starting the backend. This enables demo seeders (`ReviewDataInitializer`, `NotificationDataInitializer`) that add sample testimonials from locked demo accounts and sample notifications. Reviews without a linked booking are labeled **Đánh giá mẫu** on the landing page and in review moderation, including samples retained from older databases. Use a fresh database without the `demo` profile for ordinary use without sample records.

#### Password Recovery

Set `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, and `GYM_PASSWORD_RESET_FROM` to enable password recovery emails. Configure the SMTP provider’s credentials and TLS with Spring Mail properties. Set `GYM_PASSWORD_RESET_PUBLIC_URL` to the frontend HTTPS reset page. Local QA can use Mailpit and `http://localhost:5173/reset-password`.

Recovery links expire after 20 minutes, work once and invalidate previously issued tokens for subsequent API requests and chat connections. Without a mail host and sender, the public request still shows the generic acknowledgement and no email is sent.

#### API Testing

The project includes a Postman collection:

```text
postman_collection.json
```

Import this file into **Postman** to test the available REST API endpoints.

#### Booking Integrity Audit

Run [the read-only audit](scripts/audit-booking-integrity.sql) with a PostgreSQL connection to inspect class capacity, duplicate PT reservations, and possible package balance discrepancies. Review balance findings against package edits and manual adjustments before correcting any data.

## License

This project is developed for educational.
