-- What a recurring expense is: RENT, EMI, SIP, SUBSCRIPTION or OTHER. Existing ones become OTHER until edited.
-- Only a column with a default, so the version deployed before this keeps working.

ALTER TABLE recurring_expenses ADD COLUMN recurring_type VARCHAR(20) NOT NULL DEFAULT 'OTHER' AFTER name;
