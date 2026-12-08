package net.minecraft.client.resources;

import java.util.Map;

public class I18n {
   private static Locale i18nLocale;
   /** English alone. The liquid glass interface is English whatever language the game is set to. */
   private static final Locale ENGLISH = new Locale();
   private static boolean englishLoaded;

   static void loadEnglish(IResourceManager resourceManager) {
      ENGLISH.loadLocaleDataFiles(resourceManager, java.util.Collections.singletonList("en_US"));
      englishLoaded = true;
   }

   public static Map getEnglishProperties() {
      return ENGLISH.properties;
   }

   static void setLocale(Locale i18nLocaleIn) {
      i18nLocale = i18nLocaleIn;
   }

   public static String format(String translateKey, Object... parameters) {
      return (englishLoaded && cn.hanabi.ui.GlassSkin.active() ? ENGLISH : i18nLocale).formatMessage(translateKey, parameters);
   }

   public static Map getLocaleProperties() {
      return i18nLocale.properties;
   }
}
