-- Monthly views read one user's expenses between two dates. Without this index the database reads every
-- expense the user has. Only adds an index, so the version deployed before this keeps working.

CREATE INDEX expenses_user_date ON expenses (user_id, expense_date);
