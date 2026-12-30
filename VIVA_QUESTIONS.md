# Viva Questions and Answers

1. **What is CampusFind?** A Core Java college Lost and Found management website.
2. **Why Core Java?** It demonstrates Java fundamentals without hiding them behind frameworks.
3. **Which HTTP server is used?** JDK `com.sun.net.httpserver.HttpServer`.
4. **What is the frontend?** HTML, CSS, and vanilla JavaScript.
5. **What is the architecture?** Server/controller, service, repository, model, utility, and configuration layers.
6. **What does `Main.java` do?** Loads configuration and manually wires dependencies.
7. **What is dependency injection?** Passing required service/repository objects into constructors.
8. **What is `Repository<T>`?** A generic CRUD interface.
9. **Why generics?** To reuse repository operations for different entity types.
10. **What is abstraction?** `Item` defines shared behavior while concrete item types implement details.
11. **What is inheritance?** `LostItem` and `FoundItem` extend `Item`.
12. **What is polymorphism?** Item subclasses override type/date/serialization behavior.
13. **How are users stored?** In memory and atomically persisted to `data/users.json`.
14. **What does atomic file write mean?** Data is written to a temporary file and moved into place.
15. **How are passwords protected?** Random-salt PBKDF2-SHA256 password hashing.
16. **What is a salt?** Random bytes that make identical passwords produce different hashes.
17. **How are legacy hashes handled?** A successful login upgrades SHA-256 hashes to PBKDF2.
18. **How does OTP work?** `SecureRandom` generates a six-digit code with a ten-minute expiry.
19. **How many OTP attempts are allowed?** Five incorrect attempts.
20. **What is the login rate limit?** A configurable five-attempt sliding window.
21. **How are sessions created?** A cryptographically random 32-byte Base64URL token.
22. **How are sessions persisted?** `data/sessions.json` plus an HttpOnly SameSite cookie or Bearer header.
23. **What is RBAC?** Role-based access control for students and administrators.
24. **How are unauthorized actions stopped?** Services check ownership and `requireAdmin()` on the backend.
25. **How are item images validated?** MIME, size, Base64, and real binary magic bytes are checked.
26. **What is the maximum image size?** Five megabytes.
27. **How are private files protected?** ID cards and claim proof files require authenticated authorization.
28. **What is XSS protection?** Frontend output escaping and `nosniff` headers.
29. **What is CSRF protection?** Origin validation for cookie-authenticated state-changing requests.
30. **How does matching work?** Category is 35 points, location 25 points, and keywords up to 40 points.
31. **How is matching implemented?** Java streams, sets, intersection, tokenization, and sorting.
32. **What are claim statuses?** Pending, more information, awaiting handover, approved/rejected.
33. **Can users claim their own item?** No.
34. **Can duplicate active claims exist?** No; duplicate claims by one student are blocked.
35. **How is handover confirmed?** Finder/Admin enters the six-digit code shared by the approved claimant.
36. **How are notifications stored?** In `data/notifications.json` through a repository.
37. **What does the stats API show?** Real lost, found, returned, pending claim, and registered-student counts.
38. **How is Neon used?** `DATABASE_URL` mirrors repository snapshots into PostgreSQL.
39. **How is Render deployment handled?** One Docker image serves frontend and API on `PORT`.
40. **Why can `/health` remain public?** It contains only service status and is useful for health checks.
41. **How are production images persisted?** Public listing photos go to Cloudinary; private evidence is stored in Neon and served only after authorization.
