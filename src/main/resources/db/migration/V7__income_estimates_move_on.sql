-- Income estimates move to the next month after they are copied to income on the 1st.
-- received_day remembers the day (29, 31) that a short month cuts off. Only a nullable column,
-- so the version deployed before this keeps working.

ALTER TABLE income_estimates ADD COLUMN received_day TINYINT NULL DEFAULT NULL;
UPDATE income_estimates SET received_day = DAY(received_date);

-- Those copied on 1 January 2027 or before, when they did not move yet. The date has to change first,
-- because MariaDB uses the new month and year in the assignments that follow.
UPDATE income_estimates
SET received_date = DATE_ADD(received_date, INTERVAL TIMESTAMPDIFF(MONTH,
        STR_TO_DATE(CONCAT('1 ', month, ' ', year), '%e %M %Y'), '2027-01-01') MONTH),
    month = 'January',
    year = 2027
WHERE STR_TO_DATE(CONCAT('1 ', month, ' ', year), '%e %M %Y') < '2027-01-01';
