-- A small catalog: author -> book -> review.
-- GraphQL is useful here because one request can ask for a book, the author, and the reviews.
-- A single flat table would only show a list.
--
-- Columns stay off the (max) types. With materializeLobs left at its default of false,
-- this driver rejects String mapping of varchar(max), nvarchar(max), varbinary(max), and xml.
--
-- Identity and foreign keys are INT. SQL Server describes a BIGINT result column with type
-- token 0x7F. r2dbc-mssql 1.0.1 does not decode that token (its INT8 id is 0x75), so a BIGINT
-- id cannot be read back. INT uses token 0x38, which the driver does decode.

CREATE TABLE dbo.author (
    id INT IDENTITY (1, 1) NOT NULL CONSTRAINT pk_author PRIMARY KEY,
    first_name NVARCHAR(80) NOT NULL,
    last_name NVARCHAR(80) NOT NULL
);

CREATE TABLE dbo.book (
    id INT IDENTITY (1, 1) NOT NULL CONSTRAINT pk_book PRIMARY KEY,
    title NVARCHAR(200) NOT NULL,
    isbn NVARCHAR(17) NULL,
    published_year INT NOT NULL,
    author_id INT NOT NULL,
    CONSTRAINT fk_book_author FOREIGN KEY (author_id) REFERENCES dbo.author (id),
    CONSTRAINT ck_book_published_year CHECK (published_year BETWEEN 1 AND 9999)
);

-- SQL Server does not index a foreign-key column on its own. The nested author -> books field uses this.
CREATE INDEX ix_book_author_id ON dbo.book (author_id);

-- More than one book may omit the ISBN. A present ISBN is unique.
CREATE UNIQUE INDEX ux_book_isbn ON dbo.book (isbn) WHERE isbn IS NOT NULL;

CREATE TABLE dbo.review (
    id INT IDENTITY (1, 1) NOT NULL CONSTRAINT pk_review PRIMARY KEY,
    book_id INT NOT NULL,
    reviewer NVARCHAR(80) NOT NULL,
    rating INT NOT NULL,
    comment NVARCHAR(1000) NOT NULL,
    -- UTC clock time, stored without an offset.
    created_at DATETIME2(0) NOT NULL CONSTRAINT df_review_created_at DEFAULT SYSUTCDATETIME(),
    -- Deleting a book removes its reviews. Deleting an author does not remove books;
    -- the GraphQL mutation reports that conflict instead of cascading.
    CONSTRAINT fk_review_book FOREIGN KEY (book_id) REFERENCES dbo.book (id) ON DELETE CASCADE,
    CONSTRAINT ck_review_rating CHECK (rating BETWEEN 1 AND 5)
);

CREATE INDEX ix_review_book_id ON dbo.review (book_id);
