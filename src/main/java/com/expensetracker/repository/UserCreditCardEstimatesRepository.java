package com.expensetracker.repository;

import com.expensetracker.model.UserCreditCardEstimates;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserCreditCardEstimatesRepository extends JpaRepository<UserCreditCardEstimates, Integer> {

    // "CopiedOnIsNull": those for next month. The others were copied already and are only there to look at.
    List<UserCreditCardEstimates> findByUserIdAndCopiedOnIsNullOrderByCardName(String userId);

    List<UserCreditCardEstimates> findByUserIdAndCopiedOnIsNotNullOrderByCardNameAscUserCreditCardEstimatesIdAsc(String userId);

    Optional<UserCreditCardEstimates> findByUserCreditCardEstimatesIdAndUserIdAndCopiedOnIsNull(Integer id, String userId);

    int countByUserId(String userId);

    /** Returns all distinct userIds that have at least one credit card estimate. */
    @Query("SELECT DISTINCT c.userId FROM UserCreditCardEstimates c")
    List<String> findDistinctUserIds();

    /** A query, so that the time of the last change stays as the user left it. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE UserCreditCardEstimates c SET c.copiedOn = :day WHERE c.userId = :userId AND c.copiedOn IS NULL")
    void markCopied(String userId, LocalDate day);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM UserCreditCardEstimates c WHERE c.userId = :userId AND c.copiedOn < :day")
    void deleteCopiedBefore(String userId, LocalDate day);
}
