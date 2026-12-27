package com.raidpurpletimeline;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.runelite.client.game.ItemManager;

public class IconSpriteLoader
{
	private final ItemManager itemManager;
	private final Gson gson;
	private final Map<String, BufferedImage> embeddedIcons = new ConcurrentHashMap<>();
	private final Map<Integer, BufferedImage> itemCache = new ConcurrentHashMap<>();
	private final BufferedImage skullChestSprite;

	public IconSpriteLoader(ItemManager itemManager, Gson gson)
	{
		this.itemManager = itemManager;
		this.gson = java.util.Objects.requireNonNull(gson, "Gson must be injected");
		this.skullChestSprite = buildSkullChestSprite();
		loadEmbeddedVerifiedIcons();
	}

	private void loadEmbeddedVerifiedIcons()
	{
		try (InputStream is = IconSpriteLoader.class.getResourceAsStream("/com/raidpurpletimeline/verified_icons.json"))
		{
			if (is == null)
			{
				return;
			}
			Type mapType = new TypeToken<Map<String, String>>()
			{
			}.getType();
			Map<String, String> raw = gson.fromJson(new InputStreamReader(is, StandardCharsets.UTF_8), mapType);
			if (raw == null)
			{
				return;
			}
			for (Map.Entry<String, String> entry : raw.entrySet())
			{
				String val = entry.getValue();
				int comma = val.indexOf(',');
				String b64 = comma >= 0 ? val.substring(comma + 1) : val;
				byte[] bytes = Base64.getDecoder().decode(b64.trim());
				BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
				if (img != null)
				{
					embeddedIcons.put(entry.getKey(), img);
				}
			}
		}
		catch (Exception ignored)
		{
		}
	}

	private static BufferedImage buildSkullChestSprite()
	{
		BufferedImage img = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setColor(new Color(0x4c, 0x5f, 0x9e));
		g.fillRect(3, 5, 18, 16);
		g.setColor(new Color(0x91, 0xb0, 0xff));
		g.fillRect(4, 6, 16, 14);
		g.setColor(new Color(0x17, 0x14, 0x26));
		g.fillRect(6, 8, 12, 10);
		g.setColor(new Color(0xa3, 0xbe, 0xfc));
		g.fillRect(6, 2, 12, 4);
		g.setColor(new Color(0xc0, 0x84, 0xfc));
		g.fillRect(10, 10, 4, 3);
		g.fillRect(9, 14, 6, 2);
		g.dispose();
		return img;
	}

	public BufferedImage getIcon(int itemId, String iconKey)
	{
		if ("skullChest".equals(iconKey))
		{
			return skullChestSprite;
		}
		if (iconKey != null && embeddedIcons.containsKey(iconKey))
		{
			return embeddedIcons.get(iconKey);
		}
		if (itemId > 0)
		{
			BufferedImage cached = itemCache.get(itemId);
			if (cached != null)
			{
				return cached;
			}
			if (itemManager != null)
			{
				try
				{
					BufferedImage rlImg = itemManager.getImage(itemId);
					if (rlImg != null && rlImg.getWidth() > 1)
					{
						itemCache.put(itemId, rlImg);
						return rlImg;
					}
				}
				catch (Exception ignored)
				{
				}
			}
		}
		return skullChestSprite;
	}
}
