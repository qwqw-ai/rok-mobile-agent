package com.rok.mobileagent;

import java.util.Locale;

/**
 * User-facing catalog of independently trained game buildings.
 * The list and behavior are authored for RoK Mobile Agent; no reference APK
 * images, source code or proprietary data are distributed.
 */
public final class BuildingCatalog {
    public static final class Entry {
        public final String id, label, icon;
        private Entry(String id,String label,String icon) {this.id=id;this.label=label;this.icon=icon;}
        public String titleTemplate() {return "id_"+id;}
        public String featureTemplate() {return "building_"+id;}
    }

    private static final Entry[] BUILDINGS = {
        new Entry("townhall","Ратуша","🏰"),
        new Entry("tavern","Таверна","🍻"),
        new Entry("academy","Академия","📚"),
        new Entry("barracks","Казармы","🛡"),
        new Entry("archeryrange","Стрельбище","🏹"),
        new Entry("stable","Конюшня","🐎"),
        new Entry("hospital","Госпиталь","🏥"),
        new Entry("workshop","Мастерская","⚙"),
        new Entry("camp","Лагерь","⛺"),
        new Entry("farm","Ферма","🌾"),
        new Entry("lumbermill","Лесопилка","🌲"),
        new Entry("quarry","Каменоломня","⛏"),
        new Entry("goldmine","Золотой рудник","🪙"),
        new Entry("storehouse","Склад","📦"),
        new Entry("alliancecenter","Центр альянса","🤝"),
        new Entry("tradingpost","Торговый пост","⚖")
    };

    private BuildingCatalog() {}

    public static Entry[] entries() { return BUILDINGS.clone(); }

    public static String canonical(String raw) {
        if(raw==null) return null;
        String id=raw.toLowerCase(Locale.ROOT);
        if(id.startsWith("building_")) id=id.substring("building_".length());
        if(id.startsWith("id_")) id=id.substring("id_".length());
        if(id.equals("cityhall")) id="townhall";
        if(id.equals("range")) id="archeryrange";
        for(Entry e:BUILDINGS) if(e.id.equals(id))return e.id;
        return null;
    }

    public static Entry get(String id) {
        String normalized=canonical(id);
        if(normalized==null) return null;
        for(Entry e:BUILDINGS) if(e.id.equals(normalized)) return e;
        return null;
    }
}
