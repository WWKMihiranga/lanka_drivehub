<p align="center">
  <img src="frontend/public/photos/coupleInCar.webp" alt="A driving instructor and a learner in a car" width="100%">
</p>

<h1 align="center">DriveHub LK</h1>

<p align="center">
  <b>Find a driving school in Sri Lanka, enrol, book lessons and pay, all in one place.</b><br>
  <sub>And the story of taking it from one big app to microservices on Kubernetes, step by step.</sub>
</p>

<p align="center">
  <a href="https://github.com/WWKMihiranga/lanka_drivehub/actions/workflows/ci.yml"><img src="https://github.com/WWKMihiranga/lanka_drivehub/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <img src="https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white" alt="Java 21">
  <img src="https://img.shields.io/badge/Spring_Boot-4.1-6DB33F?logo=springboot&logoColor=white" alt="Spring Boot 4.1">
  <img src="https://img.shields.io/badge/Next.js-16-000000?logo=nextdotjs&logoColor=white" alt="Next.js 16">
  <img src="https://img.shields.io/badge/Kubernetes-1.37-326CE5?logo=kubernetes&logoColor=white" alt="Kubernetes 1.37">
  <img src="https://img.shields.io/badge/RabbitMQ-4.2-FF6600?logo=rabbitmq&logoColor=white" alt="RabbitMQ 4.2">
  <img src="https://img.shields.io/badge/Prometheus-%2B_Grafana-E6522C?logo=prometheus&logoColor=white" alt="Prometheus and Grafana">
</p>

<p align="center">
  <a href="#-what-is-drivehub">What it is</a> ·
  <a href="#-the-journey">The journey</a> ·
  <a href="#-how-it-works">How it works</a> ·
  <a href="#-in-plain-words">In plain words</a> ·
  <a href="#-try-it">Try it</a> ·
  <a href="TECHNICAL-README.md">Technical guide</a>
</p>

<br>

## 🚗 What is DriveHub?

Getting a driving licence in Sri Lanka usually means phone calls, paper receipts and guessing when a
car and an instructor are free. **DriveHub LK** puts the whole journey online, for everyone involved.

<br>

<table>
  <tr>
    <td width="25%" valign="top">
      <img src="frontend/public/photos/carKey-480.webp" alt="A hand holding a car key" width="100%"><br>
      <b>Learners</b><br>
      <sub>Compare schools near you, enrol online, book lessons, pay in instalments and track progress to the licence.</sub>
    </td>
    <td width="25%" valign="top">
      <img src="frontend/public/photos/whiteSedan-480.webp" alt="A white sedan in a car park" width="100%"><br>
      <b>Driving schools</b><br>
      <sub>Manage students, packages, vehicles and payments, with a shared calendar and SMS reminders.</sub>
    </td>
    <td width="25%" valign="top">
      <img src="frontend/public/photos/testInstructor-480.webp" alt="A driving test instructor with a clipboard" width="100%"><br>
      <b>Instructors</b><br>
      <sub>See today's lessons, set availability, take leave and record each learner's skills.</sub>
    </td>
    <td width="25%" valign="top">
      <img src="frontend/public/photos/colombo-480.webp" alt="Lotus Tower above a busy Colombo street" width="100%"><br>
      <b>Platform admin</b><br>
      <sub>Approve new schools, set plans and licence rules, and keep an eye on the whole platform.</sub>
    </td>
  </tr>
</table>

<br>

> [!NOTE]
> All people, schools and payments in the demo are **fictional**. Sign-in codes, SMS and payments are simulated.

<br>

---

## 🏁 The journey

<img src="frontend/public/photos/mountainRoad-480.webp" alt="Aerial view of a winding mountain road" align="right" width="38%">

This repo is also a **hands-on DevOps practice project**. The app started as one big backend
(a "monolith") and a website. It then moved, one careful step at a time, to containers, to
Kubernetes, and to its first microservice.

Every step changes **only one thing**. If something breaks, we know exactly which step did it.

Everything runs on a single Mac, with **no cloud bill**.

<br clear="right">
<br>

```mermaid
flowchart LR
    P0["0 · Baseline<br/>runs as one app"]
    P1["1 · Docker<br/>packed into containers"]
    P2["2 · Kubernetes<br/>runs on a cluster"]
    P3["3 · Microservices<br/>SMS gets its own service"]
    P4["4 · Operations<br/>dashboards, alerts,<br/>autoscaling, CI"]
    P5["5 · Cloud<br/>AWS, later"]
    P0 --> P1 --> P2 --> P3 --> P4 -.-> P5

    classDef done fill:#e8f5e9,stroke:#2e7d32,color:#1b5e20
    classDef next fill:#f5f5f5,stroke:#9e9e9e,color:#616161,stroke-dasharray: 4 3
    class P0,P1,P2,P3,P4 done
    class P5 next
```

<br>

| Step | In one sentence | Status |
|:--:|---|:--:|
| **0** | Make sure the existing app and all its tests run as they are | ✅ |
| **1** | Pack the backend and the website into containers that run the same anywhere | ✅ |
| **2** | Run those containers on Kubernetes, which restarts and replaces them by itself | ✅ |
| **3** | Move SMS sending out into its own small service, connected by a message queue | ✅ |
| **4** | Add live dashboards, automatic alerts, automatic scaling, and checks on every code change | ✅ |
| **5** | Run the same setup on Amazon Web Services | ⏸️ later |

<br>

---

## 🧭 How it works

Visitors only ever see **one address**. Behind it, a gateway sends each request to the right part:

```mermaid
flowchart TB
    user(["👤 Visitor's browser"])

    subgraph cluster ["Kubernetes cluster"]
        gw["🚦 Gateway<br/>one public address"]
        fe["🖥️ Website<br/>Next.js"]
        api["⚙️ Core API<br/>Spring Boot"]
        ns["✉️ Notification service<br/>Spring Boot"]
        mq[("📬 Message queue<br/>RabbitMQ")]
        db[("🗄️ Databases<br/>MySQL")]
        mon["📊 Monitoring<br/>Prometheus + Grafana"]
    end

    user --> gw
    gw -- "pages" --> fe
    gw -- "/api" --> api
    fe --> api
    api --> db
    api -- "please send this SMS" --> mq
    mq --> ns
    ns --> db
    mon -. "watches" .-> api
    mon -. "watches" .-> ns
    mon -. "watches" .-> mq
```

<br>

### Why the SMS go through a queue

When a learner asks for a sign-in code, the app **saves the request together with its own data**, in one
step. A helper then hands it to the queue, and the notification service delivers it.

So if the queue or the notification service is down, **nothing is lost**. The message simply waits and goes
out as soon as they are back. Signing in keeps working the whole time.

```mermaid
sequenceDiagram
    autonumber
    actor L as Learner
    participant A as Core API
    participant Q as Message queue
    participant N as Notification service
    L->>A: Send me a sign-in code
    A->>A: Save the code and the message, in one step
    A-->>L: Your code is on its way
    A->>Q: Hand over the message
    Note over A,Q: If the queue is down, the message waits in the database<br/>and is handed over as soon as the queue is back
    Q->>N: Deliver
    N->>L: 📱 SMS
```

<br>

---

## 💬 In plain words

New to these terms? Here they are, explained with a driving school.

<img src="frontend/public/photos/cone-480.webp" alt="An orange and white traffic cone" align="right" width="30%">

| Term | Think of it as… |
|---|---|
| **Container** | A car from the factory: it drives the same on any road. The *image* is its blueprint. |
| **Kubernetes** | The school's office manager: assigns every lesson to a free instructor, and finds a replacement when someone calls in sick. |
| **Microservice** | A specialist desk, like the one that only handles SMS. It can be fixed or upgraded without closing the school. |
| **Message queue** | The in-tray: notes wait there safely, even while the SMS desk is closed. |
| **Monitoring** | The car's dashboard: speed, fuel, and the warning lights that come on *before* the engine fails. |
| **Autoscaling** | Calling in extra instructors on a busy Saturday, and sending them home when it's quiet. |
| **CI** | An examiner who checks every change before it is allowed on the road. |

<br clear="right">
<br>

---

## ✅ Proven, not just claimed

Every step was tested on the running system, including deliberately breaking it.

| What we tried | What happened |
|---|---|
| Replaced the only API server while sending a request every 0.2 s | **305 of 305** requests succeeded: zero downtime |
| Deleted the database server | Kubernetes rebuilt it on its own, with **all data intact** |
| Switched off the message queue, then asked for a sign-in code | Sign-in **kept working**; the SMS was delivered once the queue was back |
| Left an SMS stuck for minutes | An **alert fired on its own**, and cleared itself after recovery |
| Put the website under heavy load | It grew from **2 to 5 copies in 30 seconds** |
| Ran the automated tests | **163 tests** pass (142 core API, 4 notification service, 17 website) |

The load test also found a **real bug**: under heavy traffic, visitors shared one rate limit and most of them
got errors. It was fixed and re-tested: 760 of 760 pages loaded for 100 different visitors.

<br>

---

## 🧰 Built with

| Part | Technology |
|---|---|
| Website | Next.js 16, React 19, TypeScript, Tailwind CSS |
| Core API | Java 21, Spring Boot 4.1, Spring Modulith, MySQL 8.4, Flyway |
| Notification service | Java 21, Spring Boot 4.1, RabbitMQ 4.2 |
| Containers | Docker (multi-stage builds, non-root, layered images) |
| Kubernetes | kind (local cluster), Gateway API with Traefik, Kustomize, Helm |
| Operations | Prometheus, Grafana, metrics-server with autoscaling, GitHub Actions |

<br>

---

## 🔑 Try it

You need **Docker Desktop** (with about 8 GB of memory) and a terminal.

```bash
git clone https://github.com/WWKMihiranga/lanka_drivehub.git
cd lanka_drivehub
cp .env.example .env            # then put your own random values in it (the file explains how)
docker compose up -d --build    # first run downloads and builds everything: allow 15+ minutes
```

Then open **http://localhost:3000** and sign in as a demo school owner: phone `077 100 0001`, code `246810`.

Want the full Kubernetes setup with dashboards and autoscaling? Follow the
**[technical guide](TECHNICAL-README.md)**.

<br>

---

## 📚 Learn more

| Document | For |
|---|---|
| [TECHNICAL-README.md](TECHNICAL-README.md) | Running every phase, repository map, troubleshooting log |
| [k8s/README.md](k8s/README.md) | The Kubernetes setup: architecture, commands, debugging, exercises |
| [docs/design.md](docs/phase3-design.md) | Why SMS became a microservice, and why the rest did not (yet) |
| [backend/README.md](backend/README.md) | The core API: endpoints, demo accounts, tests |
| [notification-service/README.md](notification-service/README.md) | The SMS service |
| [frontend/README.md](frontend/README.md) | The website |

<br>

---

<details>
<summary><b>📷 Photo credits</b></summary>

<br>

All photos are from [Unsplash](https://unsplash.com), used under the [Unsplash License](https://unsplash.com/license).
Thank you to the photographers.

| Photo | Photographer |
|---|---|
| Instructor and learner in a car | [@holidayextras](https://unsplash.com/photos/rfNyIluHPlo) |
| A hand holding a car key | [@ivankazlouskij](https://unsplash.com/photos/RL5ThSy5LR0) |
| White sedan in a car park | [@gitfo](https://unsplash.com/photos/DYOAKt8LGIk) |
| Driving test instructor with a clipboard | [@bastroloog](https://unsplash.com/photos/tyhpK_QelPo) |
| Lotus Tower above a busy Colombo street | [@thilinaalagiyawanna](https://unsplash.com/photos/MZ7-KEF_3b0) |
| Aerial view of a winding mountain road | [@malcoo](https://unsplash.com/photos/NmsAYdT-0hY) |
| Orange and white traffic cone | [@eduschadesoares](https://unsplash.com/photos/qxy9rs366GE) |

</details>

<p align="center"><sub>Built as a learning project · Runs on one laptop · No cloud bill</sub></p>
