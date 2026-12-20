package com.raidpurpletimeline;

import java.awt.Font;
import net.runelite.client.ui.FontManager;

public final class OsrsFontHelper
{
	private static final Font REGULAR;
	private static final Font BOLD;
	private static final Font SMALL;
	private static final Font HERO_BOLD;
	private static final boolean NATIVE_LOADED;

	static
	{
		Font reg = null;
		Font bold = null;
		Font small = null;
		boolean ok = false;
		try
		{
			reg = FontManager.getRunescapeFont();
			bold = FontManager.getRunescapeBoldFont();
			small = FontManager.getRunescapeSmallFont();
			ok = (reg != null && bold != null && small != null);
		}
		catch (Throwable ignored)
		{
		}

		if (ok)
		{
			REGULAR = reg;
			BOLD = bold;
			SMALL = small;
			HERO_BOLD = bold.deriveFont(Font.BOLD, 19f);
			NATIVE_LOADED = true;
		}
		else
		{
			REGULAR = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
			BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 12);
			SMALL = new Font(Font.MONOSPACED, Font.PLAIN, 11);
			HERO_BOLD = new Font(Font.MONOSPACED, Font.BOLD, 18);
			NATIVE_LOADED = false;
		}
	}

	private OsrsFontHelper()
	{
	}

	public static boolean isNativeOsrsFont()
	{
		return NATIVE_LOADED;
	}

	public static Font getRegular()
	{
		return REGULAR;
	}

	public static Font getBold()
	{
		return BOLD;
	}

	public static Font getSmall()
	{
		return SMALL;
	}

	public static Font getHeroBold()
	{
		return HERO_BOLD;
	}
}
