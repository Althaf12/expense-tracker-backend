# ExpenseTracker - Monthly Scheduler Enhancements

## Summary of Changes

All three requirements have been successfully implemented:

### 1. New Current Balance Update Scheduler ✅

**Created Files:**
- `CurrentBalanceUpdateService.java` - Service that updates current_closing_balance for all users
- `CurrentBalanceScheduler.java` - Scheduler that runs at 00:05 on the 1st of each month
- `AdminSchedulerController.java` - Admin controller for manual testing

**How it Works:**
- Runs 5 minutes after the monthly balance scheduler (at 00:05 AM on the 1st of each month)
- Updates current_closing_balance for ALL users based on their income month preference
- Formula depends on user's `income_month` preference in user_preferences table:
  - **P (Previous month - default):** prev_month_closing + prev_month_income - current_month_expenses
  - **C (Current month):** prev_month_closing + current_month_income - current_month_expenses
- Expenses are net of completed adjustments (refunds/cashbacks/reversals)
- Evicts the "users" cache after update to ensure fresh data

**Key Features:**
- Supports both 'P' and 'C' income month preferences
- Uses previous month's closing balance from monthly_balance table
- Handles missing preferences gracefully (defaults to 'P')
- Comprehensive error handling and logging
- Can be manually triggered via admin endpoint for testing

### 2. Income Estimates Preserved After Sync ✅

**Modified File:**
- `IncomeEstimatesService.java`

**Changes:**
- Removed `deleteAllIncomeEstimates()` method
- Updated `syncAllIncomeEstimatesToIncome()` to NOT delete income estimates after copying
- Updated comments and documentation to reflect the change
- Income estimates now remain in the table for user reference and future planning

**Behavior:**
- Monthly sync still copies all income estimates to the income table
- Income estimates are preserved for historical tracking and user convenience
- Users can still manually delete individual income estimates if needed

### 3. Credit Card Estimates Deleted After Sync ✅

**Modified Files:**
- `UserCreditCardEstimatesService.java` - Added `deleteAllCreditCardEstimates()` method
- `UserExpensesEstimatesService.java` - Calls delete method after CC estimates sync

**Changes:**
- Added new transaction method to delete all credit card estimates
- Integrated deletion into the monthly sync process
- Deletion only occurs if there were any changes (inserts/updates/deletes)
- Comprehensive logging for audit trail

**Behavior:**
- Credit card estimates are copied to user_expenses under "Credit Card" category
- After successful sync, all credit card estimates are deleted from the table
- This prevents duplication and ensures a clean state for the next month

---

## Scheduler Execution Order

The monthly schedulers now run in this sequence on the 1st of each month:

1. **00:00** - `MonthlyBalanceScheduler` - Creates monthly balance snapshot for previous month
2. **00:01** - `EstimatesScheduler` - Syncs estimates to main tables
   - Syncs expense estimates to user_expenses
   - Syncs income estimates to income (preserves estimates)
   - Syncs credit card estimates to user_expenses (deletes estimates after)
3. **00:05** - `CurrentBalanceScheduler` - Updates current_closing_balance for all users

---

## API Endpoints for Testing

New admin endpoints created for manual testing:

### Trigger Estimates Sync
```
POST /api/admin/scheduler/run-estimates-sync
```
Manually triggers the estimates sync process (expenses + income + credit cards).

### Trigger Current Balance Update
```
POST /api/admin/scheduler/run-current-balance-update
```
Manually triggers the current balance update for all users.

**Note:** These endpoints are under `/api/admin/**` path which should be secured or removed in production.

---

## Testing Recommendations

1. **Test Income Month Preferences:**
   - Create users with `income_month = 'P'` (previous)
   - Create users with `income_month = 'C'` (current)
   - Verify balance calculations are correct for both scenarios

2. **Test Income Estimates Preservation:**
   - Add some income estimates
   - Run `POST /api/admin/scheduler/run-estimates-sync`
   - Verify estimates are copied to income table but NOT deleted
   - Verify income estimates still exist in the table

3. **Test Credit Card Estimates Deletion:**
   - Add some credit card estimates
   - Run `POST /api/admin/scheduler/run-estimates-sync`
   - Verify estimates are copied to user_expenses with "Credit Card" category
   - Verify credit card estimates are DELETED after sync

4. **Test Current Balance Calculation:**
   - Set up test data with:
     - Previous month closing balance
     - Previous/current month income (based on preference)
     - Current month expenses
   - Run `POST /api/admin/scheduler/run-current-balance-update`
   - Verify the calculation: prev_closing + income - expenses

5. **Test Full Monthly Cycle:**
   - Run all three schedulers in sequence using the manual endpoints
   - Verify each step produces expected results
   - Check logs for any errors

---

## Database Impact

**No schema changes required** - all changes use existing tables and columns:
- `monthly_balance` - Provides previous month closing balance
- `income` - Receives income estimates (estimates remain in income_estimates)
- `user_expenses` - Receives expense and credit card estimates
- `user_preferences` - Provides income_month preference ('P' or 'C')
- `users.current_closing_balance` - Updated by the new scheduler

---

## Configuration

All schedulers use Spring's `@Scheduled` annotation with cron expressions:

- **MonthlyBalanceScheduler:** `0 0 0 1 * ?` (00:00 on 1st)
- **EstimatesScheduler:** `0 1 0 1 * ?` (00:01 on 1st)
- **CurrentBalanceScheduler:** `0 5 0 1 * ?` (00:05 on 1st)

These run in server time. Adjust if timezone-specific execution is needed.

---

## Rollback Plan

If issues arise:

1. **Disable New Scheduler:** Comment out `@Component` on `CurrentBalanceScheduler`
2. **Revert Income Estimates:** Uncomment deletion logic in `IncomeEstimatesService`
3. **Revert CC Estimates:** Remove deletion call in `UserExpensesEstimatesService`

All changes are service-layer only - no database migrations to revert.

---

## Files Created/Modified

**Created:**
- `service/CurrentBalanceUpdateService.java` (173 lines)
- `scheduler/CurrentBalanceScheduler.java` (44 lines)
- `admin/controller/AdminSchedulerController.java` (96 lines)

**Modified:**
- `service/IncomeEstimatesService.java` - Removed deletion logic
- `service/UserCreditCardEstimatesService.java` - Added deletion method
- `service/UserExpensesEstimatesService.java` - Integrated CC deletion, added dependency

**Total Lines Changed:** ~390 lines (3 new files, 3 modified files)

---

## Implementation Date
June 2, 2026

