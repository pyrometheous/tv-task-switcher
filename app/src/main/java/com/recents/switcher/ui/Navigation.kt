package com.recents.switcher.ui

/**
 * Which of the three vertically-stacked controls currently holds focus:
 * the "Close All" button (top), the app carousel (middle), or the
 * "Close <selected app>" control (bottom). D-pad Up/Down move between
 * these zones; D-pad Left/Right always cycle the carousel selection
 * (looping), regardless of which zone currently has focus, so the user can
 * park on "Close" and rapidly cycle+close several apps in a row.
 */
enum class FocusZone { CLOSE_ALL, CAROUSEL, CLOSE_SELECTED }

/** D-pad directions, decoupled from Android's KeyEvent constants for testability. */
enum class NavDirection { UP, DOWN, LEFT, RIGHT }
