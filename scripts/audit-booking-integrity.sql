-- Run with: psql -d gym_booking_db -f scripts/audit-booking-integrity.sql
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

-- Class capacity and counter discrepancies. Cancelled bookings do not hold seats.
SELECT gc.id AS gym_class_id,
       gc.max_capacity,
       gc.current_count AS recorded_seats,
       COUNT(cb.id) AS occupied_seats
FROM gym_classes gc
LEFT JOIN class_bookings cb ON cb.gym_class_id = gc.id
    AND cb.status IN ('CONFIRMED', 'COMPLETED', 'NO_SHOW')
GROUP BY gc.id, gc.max_capacity, gc.current_count
HAVING COUNT(cb.id) > gc.max_capacity OR COUNT(cb.id) <> gc.current_count
ORDER BY gc.id;

-- More than one reservation that occupies or has used a PT time slot.
SELECT trainer_time_slot_id, COUNT(*) AS slot_bookings
FROM pt_bookings
WHERE status IN ('PENDING', 'CONFIRMED', 'COMPLETED', 'NO_SHOW')
GROUP BY trainer_time_slot_id
HAVING COUNT(*) > 1
ORDER BY trainer_time_slot_id;

-- Candidate balance discrepancies. Package definition edits and manual
-- adjustments can explain differences. Review these rows before correcting them.
WITH charged_sessions AS (
    SELECT member_package_id
    FROM class_bookings
    WHERE status IN ('CONFIRMED', 'COMPLETED', 'NO_SHOW')
    UNION ALL
    SELECT member_package_id
    FROM pt_bookings
    WHERE status IN ('PENDING', 'CONFIRMED', 'COMPLETED', 'NO_SHOW')
)
SELECT mp.id AS member_package_id,
       p.session_count AS current_package_definition_sessions,
       COUNT(cs.member_package_id) AS sessions_charged_to_bookings,
       mp.sessions_remaining
FROM member_packages mp
JOIN packages p ON p.id = mp.package_id
LEFT JOIN charged_sessions cs ON cs.member_package_id = mp.id
GROUP BY mp.id, mp.sessions_remaining, p.session_count
HAVING mp.sessions_remaining < 0
    OR mp.sessions_remaining + COUNT(cs.member_package_id) <> p.session_count
ORDER BY mp.id;

COMMIT;
