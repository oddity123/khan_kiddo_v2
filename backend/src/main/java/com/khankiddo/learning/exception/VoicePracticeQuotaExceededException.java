package com.khankiddo.learning.exception;

/**
 * 任一人均或全站额度已用完。
 */
public class VoicePracticeQuotaExceededException extends RuntimeException {

    public VoicePracticeQuotaExceededException(String message) {
        super(message);
    }
}
