-- V8: Subscribable iCal (.ics) feed token per user

ALTER TABLE users ADD COLUMN calendar_feed_token VARCHAR(64);
CREATE UNIQUE INDEX uq_users_calendar_feed_token ON users (calendar_feed_token);
