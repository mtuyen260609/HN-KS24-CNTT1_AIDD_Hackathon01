package com.fitslot.dto;

import com.fitslot.model.ClassCategory;

public record MonthlyCategoryReport(
    ClassCategory category,
    long checkedInCount,
    long cancelledCount,
    long revenue) {}
