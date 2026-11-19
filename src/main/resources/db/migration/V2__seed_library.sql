-- Fixed ids so the README samples can call author 1 and book 1.
-- IDENTITY_INSERT of a higher id moves the identity counter forward, so the next generated id is 3, 4, and 4.

SET IDENTITY_INSERT dbo.author ON;
INSERT INTO dbo.author (id, first_name, last_name) VALUES
    (1, N'Ursula', N'Le Guin'),
    (2, N'Octavia', N'Butler');
SET IDENTITY_INSERT dbo.author OFF;

SET IDENTITY_INSERT dbo.book ON;
INSERT INTO dbo.book (id, title, isbn, published_year, author_id) VALUES
    (1, N'A Wizard of Earthsea', N'9780547773742', 1968, 1),
    (2, N'The Left Hand of Darkness', N'9780441478125', 1969, 1),
    (3, N'Kindred', N'9780807083697', 1979, 2);
SET IDENTITY_INSERT dbo.book OFF;

SET IDENTITY_INSERT dbo.review ON;
INSERT INTO dbo.review (id, book_id, reviewer, rating, comment, created_at) VALUES
    (1, 1, N'Avery Chen', 5, N'The opening title in the sample catalog.', '2026-01-15T15:00:00'),
    (2, 2, N'Avery Chen', 5, N'Second sample review, returned with the book.', '2026-01-15T15:05:00'),
    (3, 3, N'Jordan Blake', 4, N'Sample review for the second author.', '2026-01-15T15:10:00');
SET IDENTITY_INSERT dbo.review OFF;
