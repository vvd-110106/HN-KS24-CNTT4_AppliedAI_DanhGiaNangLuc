package vn.rikkei.libra.loan;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public record ReaderLoanResponse(
        Long id,
        Long bookId,
        String bookTitle,
        LocalDate borrowedAt,
        LocalDate dueDate,
        LocalDate returnedAt,
        Integer renewCount,
        String status,
        long overdueDays,
        long lateFee) {

    public static final long LATE_FEE_PER_DAY = 5000L;

    /** Gọi trong transaction vì book là LAZY. */
    public static ReaderLoanResponse from(Loan l, LocalDate today) {
        String status;
        long overdueDays;
        if (l.getReturnedAt() != null) {
            status = "RETURNED";
            overdueDays = Math.max(0L, ChronoUnit.DAYS.between(l.getDueDate(), l.getReturnedAt()));
        } else if (l.getDueDate().isBefore(today)) {
            status = "OVERDUE";
            overdueDays = ChronoUnit.DAYS.between(l.getDueDate(), today);
        } else {
            status = "ACTIVE";
            overdueDays = 0L;
        }
        long lateFee = overdueDays * LATE_FEE_PER_DAY;
        return new ReaderLoanResponse(
                l.getId(),
                l.getBook().getId(),
                l.getBook().getTitle(),
                l.getBorrowedAt(),
                l.getDueDate(),
                l.getReturnedAt(),
                l.getRenewCount(),
                status,
                overdueDays,
                lateFee);
    }
}
