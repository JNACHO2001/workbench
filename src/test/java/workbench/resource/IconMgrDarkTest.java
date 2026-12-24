/*
 * This file is part of SQL Workbench/J, https://www.sql-workbench.eu
 *
 * Copyright 2002-2026 Thomas Kellerer
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package workbench.resource;

import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class IconMgrDarkTest
{
  @Test
  public void testLightenDarkPixels()
  {
    BufferedImage img = new BufferedImage(4, 1, BufferedImage.TYPE_INT_ARGB);
    img.setRGB(0, 0, 0xFF374151); // dark slate: the color of most icons
    img.setRGB(1, 0, 0x80000000); // half transparent black: anti-aliased edge
    img.setRGB(2, 0, 0xFFD32F2F); // red: has a color, must not change
    img.setRGB(3, 0, 0x00374151); // fully transparent: must stay transparent

    BufferedImage result = IconMgr.lightenDarkPixels(img);

    assertEquals(0xFF000000 | IconMgr.DARK_MODE_ICON_COLOR, result.getRGB(0, 0));
    // the transparency is kept
    assertEquals(0x80000000 | IconMgr.DARK_MODE_ICON_COLOR, result.getRGB(1, 0));
    assertEquals(0xFFD32F2F, result.getRGB(2, 0));
    assertEquals(0, result.getRGB(3, 0) >>> 24);
  }

  @Test
  public void testLightPixelsAreNotChanged()
  {
    BufferedImage img = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
    img.setRGB(0, 0, 0xFFFFFFFF);
    img.setRGB(1, 0, 0xFFCCCCCC);
    BufferedImage result = IconMgr.lightenDarkPixels(img);
    assertEquals(0xFFFFFFFF, result.getRGB(0, 0));
    assertEquals(0xFFCCCCCC, result.getRGB(1, 0));
  }
}
