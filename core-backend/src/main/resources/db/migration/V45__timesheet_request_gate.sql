-- Serialize request submission with department confirmation and company lock per timesheet month.
CREATE TABLE timesheet_request_gates (
    year INT NOT NULL,
    month INT NOT NULL,
    PRIMARY KEY (year, month)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
