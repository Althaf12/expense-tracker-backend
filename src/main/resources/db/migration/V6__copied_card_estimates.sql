-- Card estimates stay for one more month after they are copied to planned expenses, for viewing only.
-- Empty means not copied yet. Only a nullable column, so the version deployed before this keeps working.

ALTER TABLE user_credit_card_estimates ADD COLUMN copied_on DATE NULL DEFAULT NULL;
