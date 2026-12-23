package com.expensetracker.controller;

import com.expensetracker.dto.TagSummary;
import com.expensetracker.security.UserScope;
import com.expensetracker.service.TagService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The signed-in user's tags with what was spent under each. */
@RestController
@RequestMapping("/api/tags")
public class TagController {

    private final TagService service;

    public TagController(TagService service) {
        this.service = service;
    }

    @GetMapping
    public List<TagSummary> list() {
        return service.summaries(UserScope.requireCurrentUserId());
    }
}
