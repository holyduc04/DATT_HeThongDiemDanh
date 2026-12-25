-- Support continuous chained cutoff periods (start_date = prev end_date + 1, end_date = actual cutoff date when locked)
ALTER TABLE timesheet_periods
    ADD COLUMN start_date DATE NULL AFTER `year`,
    ADD COLUMN end_date DATE NULL AFTER start_date;
