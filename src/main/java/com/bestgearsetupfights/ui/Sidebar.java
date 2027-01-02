package com.bestgearsetupfights.ui;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.*;
import static com.bestgearsetupfights.ui.PanelParts.*;

/** Controls and spacing specific to the Fights sidebar. */
@lombok.experimental.UtilityClass class Sidebar{
/** The narrowest column wrapped text is shown in: a card inside Best Gear Setup's panel. */
final int WRAP=168;


String tip(String key){return com.bestgearsetupfights.plan.Fights.tip(key);}

/** A full-width gap this tall in a column. */
JPanel spacer(int height){return strut(clearPanel(new FlowLayout()),height);}

/** A section heading: bold, in the theme's accent. */
JPanel heading(String text){return left(heading(new JLabel(text)));}

JComponent heading(JComponent header){Controls.ownColours(header);
	return bold(header,Theme.color("accent"),8,2);}

JComponent bold(JComponent header,Color color,int top,int bottom){
	header.setFont(FontManager.getRunescapeBoldFont());
	header.setForeground(color);
	if(header instanceof JButton)((JButton)header).setMargin(new Insets(top,0,bottom,0));
	else header.setBorder(new EmptyBorder(top,0,bottom,0));
	return header;}

/** Small grey text that wraps to the width it is given. */
JPanel note(String text){return left(text(text,ColorScheme.LIGHT_GRAY_COLOR));}

/** Small wrapping text in this colour. */
JTextArea text(String text,Color color){var area=new JTextArea(text);
	area.setLineWrap(true);
	area.setWrapStyleWord(true);
	area.setEditable(false);
	area.setFocusable(false);
	area.setOpaque(false);
	area.setFont(FontManager.getRunescapeSmallFont());
	area.setForeground(color);
	area.setBorder(new EmptyBorder(2,0,2,0));
	// Wrapped for a narrow column until it is laid out, so its preferred height is never one long line's.
	area.setSize(WRAP,Short.MAX_VALUE);
	return area;}

/** The component at its own size in the middle of a full-width row. */
JPanel centred(Component c){var row=clearPanel(new FlowLayout(FlowLayout.CENTER,0,0));
	row.add(c);
	row.setAlignmentX(Component.LEFT_ALIGNMENT);
	return row;}

/** A checkbox shared by the raid and settings cards. */
JCheckBox check(String key,String text,boolean value,String tip,java.util.function.Consumer<Boolean> onChange){var box=new JCheckBox(text,value);
	box.setName(key);
	Controls.checkBox(box);
	box.setFont(FontManager.getRunescapeSmallFont());
	box.setForeground(Color.WHITE);
	box.setOpaque(false);
	box.setToolTipText(tip);
	box.addActionListener(e-> onChange.accept(box.isSelected()));
	return box;}

/** A caption above a full-width control. */
JPanel captioned(String caption,JComponent control,String tip){return field(caption,control,tip,false);}

/** A label beside a compact control such as a spinner. */
JPanel inline(String caption,JComponent control,String tip){return field(caption,control,tip,true);}

private JPanel field(String caption,JComponent control,String tip,boolean inline){var row=clearPanel(new BorderLayout(4,inline?0:2));
	var label=inline?small(caption,Color.WHITE):Controls.caption(caption);
	label.setLabelFor(control);
	if(inline)label.setToolTipText(tip);
	control.setToolTipText(tip);
	row.add(label,inline?BorderLayout.CENTER:BorderLayout.NORTH);
	row.add(control,inline?BorderLayout.EAST:BorderLayout.CENTER);
	var wrap=clear(row);
	wrap.setBorder(new EmptyBorder(3,0,1,0));
	return wrap;}

/** A row of a column that lets what holds it show through. */
JPanel clear(Component c){var row=left(c);
	row.setOpaque(false);
	return row;}

/** A whole-number spinner styled as a field; {@code onChange} hears the values the player sets. */
JSpinner spinner(String name,int min,int max,int value,java.util.function.IntConsumer onChange){var spinner=new JSpinner(new SpinnerNumberModel(Math.max(min,Math.min(max,value)),min,max,1));
	spinner.setName(name);
	var editor=new JSpinner.NumberEditor(spinner,"#");
	spinner.setEditor(editor);
	editor.getTextField().setColumns(3);
	Controls.field(spinner);
	spinner.addChangeListener(e->onChange.accept(((Number)spinner.getValue()).intValue()));
	return spinner;}

/** A drop-down styled as a field, which doesn't take the keyboard. */
<T> JComboBox<T> combo(String name,java.util.List<T> values,T selected){var box=new JComboBox<T>();
	values.forEach(box::addItem);
	box.setSelectedItem(selected);
	box.setName(name);
	box.setFocusable(false);
	box.setFont(FontManager.getRunescapeSmallFont());
	Controls.field(box);
	// Sized by the column it is in, not by its longest entry.
	int height=box.getPreferredSize().height;
	box.setMinimumSize(new Dimension(0,height));
	box.setPreferredSize(new Dimension(40,height));
	return box;}}
