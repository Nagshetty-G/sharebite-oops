# ShareBite — 14-Slide College Project Review Presentation

**Theme Palette:** Dark Blue (`#0F172A`) + Crisp White (`#FFFFFF`) + Emerald Accent (`#10B981`)  
**Font Style:** Clean Sans-Serif (`Segoe UI` / `Plus Jakarta Sans`)

---

## Slide 1: Title Slide
- **Title:** ShareBite — *Share a Bite, Share Hope*
- **Subtitle:** Surplus Food Redistribution & Volunteer Delivery Platform
- **Team:** `[Member 1]`, `[Member 2]`, `[Member 3]`, `[Member 4]`
- **Department & College:** `[Department of CSE]`, `[BMSCE / College Name]`
- **Project Guide:** `[Guide Name]`
- **Suggested Visual:** ShareBite circular `SB` logo badge on a dark blue gradient background.
- **Speaker Notes:** Good morning, respected faculty. Today we present ShareBite, a Java 17 and JavaFX desktop application (with a live web companion) that rescues surplus food and delivers it to shelters in need.

---

## Slide 2: Problem Statement & Background
- Tons of safe, edible food are wasted daily at hotels and events.
- Orphanages, old age homes, and shelters face daily food shortages.
- No real-time bridge connects surplus food donors with nearby shelters.
- Perishable food spoils within hours without fast pickup coordination.
- **Suggested Visual:** Split-comparison icon chart (Wasted Event Food vs. Empty Plates).
- **Speaker Notes:** Every day in cities like Bengaluru, events discard fresh meals while nearby shelters struggle. The core issue is not a lack of food, but a lack of real-time coordination.

---

## Slide 3: Existing Challenges & Gaps
- Manual phone calls to NGOs are slow and unreliable.
- Donors fear liability without food-safety and freshness checks.
- Two shelters may accidentally claim the same food batch.
- Language barriers prevent local staff and volunteers from using English-only tools.
- **Suggested Visual:** 4 warning-badge cards highlighting Speed, Safety, Conflicts, and Language.
- **Speaker Notes:** Existing informal methods fail because food spoils quickly and multiple receivers may try to claim the same batch simultaneously. Language barriers also limit adoption among kitchen staff and volunteers.

---

## Slide 4: Proposed Solution & Objectives
- Centralized platform connecting **Donors**, **Receivers**, **Delivery Volunteers**, and **Admins**.
- Mandatory pre-posting food-safety checklist and automatic expiry tracking.
- Atomic database locking prevents two receivers from claiming the same meal.
- Distance-sorted discovery using Haversine math and live road maps.
- **Suggested Visual:** 4-role ecosystem diagram (Donor → Volunteer → Receiver, overseen by Admin).
- **Speaker Notes:** ShareBite solves these gaps with role-based workflows, strict safety checks, and location-aware matching so surplus meals reach shelters safely before they expire.

---

## Slide 5: Why This Topic Was Chosen
- High social impact addressing both hunger and urban food waste.
- Demonstrates core Java OOP, JavaFX GUI, JDBC transactions, and multithreading.
- Runs locally with MySQL or via a live public web preview.
- Modular 4-package design allows clean 4-student parallel development.
- **Suggested Visual:** 4-quadrant value matrix (Social Impact, OOP Depth, Feasibility, Teamwork).
- **Speaker Notes:** We chose ShareBite because it solves a real community problem while naturally showcasing every course requirement—from inheritance and generics to JDBC transactions and background threads.

---

## Slide 6: Key Features
- **Donor Portal:** Safety checklist, quick food posting, history table, CSV export.
- **Receiver Feed:** Distance/diet filters, live expiry countdowns, one-click claim, rating.
- **Volunteer Tracker:** Live GPS road routing, pickup-to-drop stepper, real-time phone alerts.
- **Admin & Multilingual:** Partner approvals, animated impact charts, 6 Indian languages.
- **Suggested Visual:** 4 feature cards with role-colored accent strips (Emerald, Orange, Teal, Indigo).
- **Speaker Notes:** Each role gets a tailored dashboard. Donors post in seconds, Receivers claim nearest meals, Volunteers follow live road routes, and Admins verify every partner.

---

## Slide 7: System Architecture Diagram
- **UI Layer:** JavaFX 21 (FXML + CSS) + WebView Leaflet Map.
- **Service Layer:** Business rules, Haversine sorting, `ScheduledExecutorService` auto-expiry.
- **DAO Layer:** Plain JDBC `PreparedStatement` with `CrudDao<T, ID>` and transactions.
- **Database Layer:** MySQL (`sharebite_db`, 8 tables) + Neon PostgreSQL for web sync.
- **Suggested Visual:** 4-tier vertical architecture block diagram (`UI → Service → DAO → DB`).
- **Speaker Notes:** We followed a strict 4-layer architecture. The UI never writes SQL directly; it calls Services, which call DAOs using `PreparedStatement` and `try-with-resources`.

---

## Slide 8: AI Assistant & Smart Workflow
- **Chatbot UI:** Floating `✦ AI` button reachable from every screen.
- **Background Execution:** Java `HttpClient` / serverless API runs off the UI thread.
- **LLM Integration:** Calls Gemini / OpenAI with user's selected language context.
- **Offline Fallback:** Built-in `HashMap` FAQ ensures answers work without internet.
- **Suggested Visual:** Data-flow diagram (`User Query → Background Task → Gemini API / Offline FAQ → Reply`).
- **Speaker Notes:** Our AI Assistant helps users donate, claim, or check food-safety rules in their chosen language. All network calls run on background threads so the GUI never freezes.

---

## Slide 9: Tech Stack & Choice Justification
- **Java 17 & JavaFX 21:** Strong OOP, modern desktop UI, FXML/CSS separation.
- **MySQL + Plain JDBC:** Reliable relational storage with explicit `commit`/`rollback` control.
- **Leaflet + OSRM:** Free interactive maps and real road-following routes.
- **Maven + JUnit 5:** Clean dependency management and automated unit testing.
- **Gemini API + ntfy.sh:** Multilingual AI help and zero-cost real-time phone alerts.
- **Suggested Visual:** Clean 2-column Tech Stack icon grid (Technology → One-line Reason).
- **Speaker Notes:** Every tool was chosen to respect pure Java course constraints while still delivering modern features like live maps, multilingual support, and real-time notifications.

---

## Slide 10: UI / Demo Screenshots
- `[Placeholder 1: Animated Splash Screen & Language Picker]`
- `[Placeholder 2: Donor Bento Form & Live Drop Preview]`
- `[Placeholder 3: Receiver Food Drop Feed & Live Countdown]`
- `[Placeholder 4: Delivery Volunteer Live Map & Admin Analytics Chart]`
- **Suggested Visual:** 2×2 grid of framed application screenshots (Dark & Light modes).
- **Speaker Notes:** Here are screenshots of our working JavaFX desktop app and live web deployment, showing Dark Mode, Hindi/Kannada translations, and the live road-tracking map.

---

## Slide 11: Sustainable Development Goals (SDG) Alignment
- **SDG 2 (Zero Hunger):** Redirects surplus meals directly to orphanages and old age homes.
- **SDG 12 (Responsible Consumption & Production):** Cuts edible food waste from hotels and events.
- **SDG 11 (Sustainable Cities & Communities):** Builds cleaner, hunger-resilient local urban networks.
- **SDG 10 (Reduced Inequalities):** Multilingual UI ensures equal access across regional languages.
- **SDG 17 (Partnerships for the Goals):** Unites donors, volunteers, shelters, and supporters.
- **Suggested Visual:** Official SDG color badges (`SDG 2`, `SDG 11`, `SDG 12`, `SDG 10`, `SDG 17`) linked to ShareBite features.
- **Speaker Notes:** ShareBite directly supports five UN Sustainable Development Goals—primarily SDG 2 (Zero Hunger) and SDG 12 (Responsible Consumption), while SDG 10 is addressed through 6-language accessibility.

---

## Slide 12: Implementation Plan & Timeline (11 Weeks)
- **Weeks 1–3:** Problem analysis, 4-layer architecture, ER & UML diagrams, MySQL schema.
- **Weeks 4–5:** OOP hierarchy (`User` subclasses), interfaces, enums, custom exceptions.
- **Weeks 6–8:** JavaFX screens, JDBC DAOs, Haversine, File I/O, maps, AI chatbot.
- **Weeks 9–11:** JUnit 5 testing (15+ unit tests), bug fixes, documentation, final demo.
- **Suggested Visual:** Horizontal 4-phase Gantt/milestone bar chart.
- **Speaker Notes:** We executed the project in structured phases over 11 weeks, completing design first, then OOP models, GUI, database transactions, advanced features, and testing.

---

## Slide 13: Challenges, Risks & Mitigations
- **Double-Claim Race Condition:** Solved with MySQL `SELECT ... FOR UPDATE` transactions.
- **Stale/Spoiled Food:** Solved via `ScheduledExecutorService` auto-expiry background thread.
- **Offline Internet Loss:** Solved with `HashMap` FAQ fallback and manual coordinate entry.
- **UI Freezing on Network Calls:** Solved using JavaFX `Task` and `Platform.runLater`.
- **Suggested Visual:** 2-column Risk → Mitigation table with green checkmark icons.
- **Speaker Notes:** Our biggest technical risk was two shelters claiming the same food at once. Using JDBC row-level locking (`FOR UPDATE`) and transactions completely prevents double-claiming.

---

## Slide 14: Conclusion, Future Scope & Q&A
- **Conclusion:** ShareBite delivers a safe, fast, multilingual food-rescue platform.
- **Future Scope:** Native Android/iOS app, IoT cold-chain sensors, automated NGO scheduling.
- **Community Support:** Built-in portal for monetary, vehicle, and container pledges.
- **Thank You:** Questions & Live Demo!
- **Suggested Visual:** Impact summary badge + "Thank You / Q&A" clean dark-blue closing slide.
- **Speaker Notes:** In conclusion, ShareBite turns surplus food into hope while demonstrating strong Java engineering. Thank you—we are now happy to take your questions and show the live demo.

---

## 5 Likely Faculty Viva Questions & Short Answers

1. **Q: How do you prevent two receivers from claiming the same food simultaneously?**  
   **A:** Inside `DonationDao.claimDonation()`, we disable auto-commit, lock the row using `SELECT ... FOR UPDATE`, verify it is still `POSTED` and not expired, update it to `CLAIMED`, and `commit()` (or `rollback()` if anything fails).

2. **Q: Where did you apply Polymorphism and Inheritance?**  
   **A:** `User` is an `abstract` base class extended by `Donor`, `Receiver`, `DeliveryPerson`, and `Admin`. Each overrides `getDashboardTitle()`, and `AuthService` processes a `List<User>` polymorphically through the base type.

3. **Q: How does ShareBite calculate the nearest food without Google's paid Distance Matrix API?**  
   **A:** `DistanceUtil` implements the **Haversine formula** in pure Java using `EARTH_RADIUS_KM = 6371.0` and sorts listings nearest-first with a `PriorityQueue`.

4. **Q: Why do you use `Platform.runLater()` and `Task` in JavaFX?**  
   **A:** JavaFX UI components can only be updated on the JavaFX Application Thread. Running database, map, and AI HTTP calls on background `Task` threads prevents the GUI from freezing.

5. **Q: How does your app handle offline environments?**  
   **A:** `ChatbotService` falls back to a local `HashMap` FAQ, `DistanceUtil` computes distances locally, and the map displays an offline notice while allowing manual latitude/longitude entry.
