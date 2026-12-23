package com.expensetracker.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;


@Entity
@Table(name = "expense_tags")
@IdClass(ExpenseTag.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class ExpenseTag {

    public record Key(Integer expensesId, Integer tagId) implements java.io.Serializable {}

    @Id
    @Column(name = "expenses_id")
    private Integer expensesId;

    @Id
    @Column(name = "tag_id")
    private Integer tagId;

    public ExpenseTag(Integer expensesId, Integer tagId) {
        this.expensesId = expensesId;
        this.tagId = tagId;
    }
}
