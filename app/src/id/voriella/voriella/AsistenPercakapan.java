package id.voriella.voriella;

/** Satu percakapan, di mesin mana pun: Pi (AsistenDiri.Bicara), atau yang cadangan (AsistenAgen). */
interface AsistenPercakapan {
    /** now: waktu sekarang, untuk "besok" dan "jam 7 nanti". notes: catatannya, dibacakan di awal percakapan saja. Null bila selesai, atau apa yang salah. */
    String ask(String question, String now, String notes);

    void stop();
}
