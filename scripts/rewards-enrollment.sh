#!/usr/bin/env bash
# An old member cannot enroll, and enrolling twice creates two enrollments.
source "$(dirname "$0")/lib.sh"

say "A member who joined long ago, and is in the audience"
enroll M-OLD; echo

say "The same member enrolls twice"
enroll M2; echo
enroll M2; echo
psql_in rewards_db "SELECT member_id, count(*) AS enrollments FROM assignment.offer_enrollment GROUP BY member_id"

say "Known limitation: M-OLD is MEMBER_NOT_FOUND, and M2 is enrolled more than once (so would be paid more than once)"
