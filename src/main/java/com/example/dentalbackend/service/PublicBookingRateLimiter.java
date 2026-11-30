package com.example.dentalbackend.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PublicBookingRateLimiter {

    private final JdbcTemplate jdbc;

    public PublicBookingRateLimiter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean allow(String clientIp) {
        return jdbc.query("""
                INSERT INTO public_booking_rate_limit (client_ip, request_times, last_request_at)
                VALUES (?, ARRAY[clock_timestamp()], clock_timestamp())
                ON CONFLICT (client_ip) DO UPDATE
                SET request_times = array_append(ARRAY(
                        SELECT request_time FROM unnest(public_booking_rate_limit.request_times) AS request_time
                        WHERE request_time > clock_timestamp() - INTERVAL '1 minute'
                    ), clock_timestamp()),
                    last_request_at = clock_timestamp()
                WHERE (SELECT count(*) FROM unnest(public_booking_rate_limit.request_times) AS request_time
                       WHERE request_time > clock_timestamp() - INTERVAL '1 minute') < 5
                RETURNING client_ip
                """, result -> {
            return result.next();
        }, clientIp);
    }

    @Scheduled(fixedDelay = 60000)
    public void removeExpiredEntries() {
        jdbc.update("DELETE FROM public_booking_rate_limit WHERE last_request_at <= clock_timestamp() - INTERVAL '1 minute'");
    }
}
