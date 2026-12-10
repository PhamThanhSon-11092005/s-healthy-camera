package com.app_theo_doi_suc_khoe.monitor;

interface VoiceProvider {
    String name();
    String initialState();
    boolean configured();
    boolean allows(String eventKind);
}

