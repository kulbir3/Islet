# 🎟️ Seatify – Event Seat Booking System

Seatify is a web-based event seat booking application developed using Java and Spring Boot. It allows users to explore events, check seat availability, select seats, and manage their bookings.

The system also provides an admin panel where administrators can manage event categories, venues, events, and bookings.

## ✨ Features

### 👤 User Features
- User registration and login.
- Secure password encryption using BCrypt.
- Browse available events.
- Search and filter events by name, category, and date.
- View event details and seat availability.
- Select available seats.
- Book multiple seats.
- Automatically calculate total booking prices.
- View booking history.

### 🛠️ Admin Features
- Admin authentication and role-based access.
- Manage event categories.
- Add, update, and delete venues.
- Create and manage events.
- Upload event images.
- Set event dates and times.
- Manage bookings.

## 🛠️ Technologies Used

| Technology | Purpose |
|---|---|
| Java 21 | Main programming language |
| Spring Boot 3 | Backend application framework |
| Spring MVC | Handles web requests |
| Spring Data JPA | Database operations |
| Spring Security | Authentication and authorization |
| Hibernate | Object-relational mapping |
| MySQL | Relational database |
| Thymeleaf | Server-side page rendering |
| Bootstrap 5 | Responsive user interface |
| HTML5 | Web page structure |
| CSS3 | Styling |
| JavaScript | Client-side functionality |
| Maven | Dependency and build management |
| Lombok | Reduces boilerplate code |
| JUnit & Mockito | Application testing |

## 📋 Requirements

Before running the project, install:

- JDK 21 or later compatible with the project configuration.
- MySQL Server.
- Maven.
- Git.
- IntelliJ IDEA or another Java IDE.

## 🚀 Installation and Setup

### 1. Clone the Repository

```bash
git clone https://github.com/kulbir3/seatify.git
cd seatify
```

### 2. Create the Database

Open MySQL and execute:

```sql
CREATE DATABASE seatify;
```

### 3. Configure Database Connection

Open:

`src/main/resources/application.properties`

Configure your MySQL credentials:

```properties
spring.application.name=seatify

spring.datasource.url=jdbc:mysql://localhost:3306/seatify
spring.datasource.username=YOUR_USERNAME
spring.datasource.password=YOUR_PASSWORD

spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

spring.jpa.hibernate.ddl-auto=validate
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.format_sql=true
```

Replace `YOUR_USERNAME` and `YOUR_PASSWORD` with your MySQL credentials.

**Note:** Keep your database credentials private. Never commit passwords or API keys to GitHub.

### 4. Build the Project

```bash
mvn clean install
```

### 5. Run the Application

```bash
mvn spring-boot:run
```

### 6. Open the Application

Once the application starts, visit:

```text
http://localhost:8080
```

## 📂 Project Structure

Seatify follows a layered architecture.

```text
seatify/
│
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/seatify/
│   │   │       ├── config/
│   │   │       ├── controller/
│   │   │       ├── entity/
│   │   │       ├── repository/
│   │   │       ├── service/
│   │   │       └── SeatifyApplication.java
│   │   │
│   │   └── resources/
│   │       ├── static/
│   │       │   ├── css/
│   │       │   ├── js/
│   │       │   └── images/
│   │       ├── templates/
│   │       └── application.properties
│   │
│   └── test/
│
├── pom.xml
└── README.md
```

*Note: The structure above represents the main architectural organization. Individual folders and packages may differ as the project develops.*

## 🏗️ Application Architecture

The application uses a layered architecture:

| Layer | Responsibility |
|---|---|
| Controller | Handles HTTP requests and responses |
| Service | Contains application business logic |
| Repository | Communicates with the database |
| Entity | Represents database tables |
| Config | Contains application and security configuration |
| View | Displays pages using Thymeleaf |

## 🔐 Security

Seatify uses Spring Security to protect application resources.

- BCrypt password hashing.
- Role-based access control.
- Separate USER and ADMIN permissions.
- Protected admin routes.
- Authentication required for booking-related features.
- Seat availability validation during booking.

## 🧪 Testing

Run automated tests using:

```bash
mvn test
```

## 🔮 Future Improvements

Possible improvements include:

- Online payment integration.
- Email booking confirmations.
- QR-code-based digital tickets.
- Event ratings and reviews.
- Additional booking management features.

## 🎓 Project Information

| Detail | Description |
|---|---|
| Project Name | Seatify |
| Project Type | Web-Based Event Seat Booking System |
| Project Purpose | College Academic Project |
| Backend | Java, Spring Boot |
| Database | MySQL |
| Frontend | Thymeleaf, HTML, CSS, JavaScript, Bootstrap |
| Build Tool | Maven |

## 👨‍💻 Author

**Kulbir Bist**

GitHub: [@kulbir3](https://github.com/kulbir3)

## 📄 License

No license has been specified for this project yet.
