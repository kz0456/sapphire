package dev.customcolors.cit;

/**
 * Lets an item stack remember which rules it matched, so that its data is not searched every frame.
 */
public interface CitMemo {
    CitMatch customcolors$match();

    void customcolors$match(CitMatch match);
}
