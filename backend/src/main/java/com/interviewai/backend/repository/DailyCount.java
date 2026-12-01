// Used by date-grouped queries for administration trends.
package com.interviewai.backend.repository;

import java.time.LocalDate;

// A projection that reads only a date and its aggregate count.
public interface DailyCount {
    // The grouped database date becomes the chart label.
    LocalDate getDay();

    // The aggregate count can exceed the range of an int.
    long getTotal();
}
