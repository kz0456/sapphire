package dev.replay.api;

/**
 * The reason why an offer ended.
 *
 * <p>{@code CANCELLED} is used if the connection changed or clips were switched off.
 */
public enum OfferEnd { ACCEPTED, DECLINED, TIMED_OUT, CANCELLED }
