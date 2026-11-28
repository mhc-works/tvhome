package com.mhc_works.tvhome;

import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Input and channel cards, for the Recent TV strip and the TV tab. Built off the main thread, then handed over. */
final class TvCards {
    static final long LOGO_FADE_MS = 200;

    private TvCards() { }

    /** What a card shows at its top: the Senderlogo, the station's number in the logo's box, or its kind as an icon. */
    enum Face { LOGO, NUMBER, ICON }

    static final class Tile {
        final TvInputs.Input input;
        final TvChannels.Channel channel;
        /** The whole name, "7 Channel name", for menus and TalkBack. */
        final String title;
        /** The channel number the card shows as its own figure; null for an input or a channel without one. */
        final String number;
        /** The name line beside the number: the title without the number. */
        final String name;
        /** Second line: what is on, or that it was used last; null for none. */
        final String subtitle;
        /** The input the launcher switched to last: the platform does not say which one is on. */
        final boolean current;

        Tile(TvInputs.Input input, String subtitle, boolean current) {
            this.input = input;
            this.channel = null;
            this.title = input.label;
            this.number = null;
            this.name = input.label;
            this.subtitle = subtitle;
            this.current = current;
        }

        Tile(TvChannels.Channel channel, String subtitle) {
            this.input = null;
            this.channel = channel;
            String num = channel.number.trim(), label = channel.name.trim();
            boolean both = !num.isEmpty() && !label.isEmpty();
            this.number = both ? num : null;
            this.name = both ? label : num + label;
            this.title = both ? num + " " + label : name;
            this.subtitle = subtitle;
            this.current = false;
        }

        /** HiddenItems key, shared with Recent TV. */
        String key() {
            return input != null ? RecentTv.key(RecentTv.INPUT, input.id)
                    : RecentTv.key(RecentTv.CHANNEL, String.valueOf(channel.id));
        }

        int icon() {
            if (channel != null || input.isTuner()) return R.drawable.ic_livetv;
            return input.isHdmi() ? R.drawable.ic_input : R.drawable.ic_av;
        }
    }

    static final class Adapter extends CardRow.Adapter<Adapter.Holder> {
        private final Consumer<Tile> open;
        private final boolean grid;
        private final int layout;
        private final ImageCache images;
        private final TvLogos logos;
        private List<Tile> items = new ArrayList<>();
        private IntConsumer logoFaded;

        /**
         * Cards from {@code layout}: item_tv for stations and mixed rows, or the lower item_tv_input for a strip of
         * inputs only, which has no logo, number or second line.
         */
        Adapter(int row, CardRow.Listener listener, Consumer<Tile> open, boolean grid, int layout, Config cfg,
                ImageCache images, TvLogos logos) {
            super(row, listener, cfg);
            this.open = open;
            this.grid = grid;
            this.layout = layout;
            this.images = images;
            this.logos = logos;
        }

        /** A station's logo has arrived: its tiles are bound again. */
        void logoArrived(String station) {
            for (int i = 0; i < items.size(); i++) {
                Tile t = items.get(i);
                if (t.channel != null && station.equals(t.channel.name)) notifyItemChanged(i, Boolean.TRUE);
            }
        }

        /** Called with a tile's position once a Senderlogo that arrived late is shown on it. */
        void onLogoShown(IntConsumer listener) {
            logoFaded = listener;
        }

        /** The Senderlogo the bound card at {@code position} shows, or null: no card bound, or no logo on it. */
        Drawable logoAt(RecyclerView list, int position) {
            RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(position);
            if (!(holder instanceof Holder) || ((Holder) holder).logo == null) return null;
            ImageView logo = ((Holder) holder).logo;
            return logo.getVisibility() == View.VISIBLE ? logo.getDrawable() : null;
        }

        void setItems(List<Tile> tiles) {
            items = tiles;
            notifyDataSetChanged();
        }

        Tile tileAt(int position) {
            return items.get(position);
        }

        @Override
        public int getItemViewType(int position) {
            return CardRow.viewType(grid ? layout : -layout, row);
        }

        @Override
        public long getItemId(int position) {
            return items.get(position).key().hashCode();
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
            if (grid) v.getLayoutParams().width = ViewGroup.LayoutParams.MATCH_PARENT;
            return new Holder(v);
        }

        /** A logo that arrives while its tile is on screen fades in; a plain bind shows it at once. */
        @Override
        public void onBindViewHolder(@NonNull Holder h, int position, @NonNull List<Object> payloads) {
            onBindViewHolder(h, position);
            if (h.logo == null) return;
            h.logo.animate().cancel();
            if (payloads.isEmpty() || h.logo.getVisibility() != View.VISIBLE) {
                h.logo.setAlpha(1f);
                return;
            }
            h.logo.setAlpha(0f);
            h.logo.animate().alpha(1f).setDuration(LOGO_FADE_MS).start();
            if (logoFaded != null) logoFaded.accept(position);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Tile t = items.get(position);
            sync(h.card);
            h.card.setContentDescription(A11y.cardLabel(t.title, t.subtitle));
            h.title.setText(t.name);
            h.icon.setImageResource(t.icon());
            h.current.setVisibility(t.current ? View.VISIBLE : View.GONE);
            h.card.setOnClickListener(v -> open.accept(t));
            // An input card (item_tv_input) has only its icon, name and dot; the status dot says what the line would.
            if (h.logo == null) return;
            h.number.setText(t.number);
            h.number.setVisibility(t.number != null ? View.VISIBLE : View.GONE);
            h.subtitle.setText(t.subtitle);
            h.subtitle.setVisibility(t.subtitle != null ? View.VISIBLE : View.GONE);
            // Only a logo already on disk; the name stays, and the logo takes the number's or the icon's place.
            String logo = t.channel == null ? null : logos.pathFor(t.channel.name);
            if (logo != null) {
                // The logo box in item_tv.xml less its padding: logos are decoded no larger.
                android.content.res.Resources res = h.card.getResources();
                int width = Math.round(res.getDimension(R.dimen.tv_card_logo_width)
                        - 2 * res.getDimension(R.dimen.tv_card_logo_padding_x));
                images.loadWithAlpha(logo, width, h.logo);
            } else {
                ImageCache.clear(h.logo);
                h.logo.setImageDrawable(null);
            }
            Face face = TvFacePick.of(t.channel != null, logo != null, t.number != null);
            h.logo.setVisibility(face == Face.LOGO ? View.VISIBLE : View.GONE);
            h.logoNumber.setText(t.number);
            h.logoNumber.setVisibility(face == Face.NUMBER ? View.VISIBLE : View.GONE);
            h.icon.setVisibility(face == Face.ICON ? View.VISIBLE : View.GONE);
        }

        /** On an input card (item_tv_input) logo, logoNumber, number and subtitle are null. */
        final class Holder extends RecyclerView.ViewHolder {
            final View card;
            final ImageView icon;
            final ImageView logo;
            final View current;
            final TextView logoNumber;
            final TextView number;
            final TextView title;
            final TextView subtitle;

            Holder(View v) {
                super(v);
                card = v.findViewById(R.id.card);
                icon = v.findViewById(R.id.icon);
                logo = v.findViewById(R.id.logo);
                current = v.findViewById(R.id.current);
                logoNumber = v.findViewById(R.id.logoNumber);
                number = v.findViewById(R.id.number);
                title = v.findViewById(R.id.title);
                subtitle = v.findViewById(R.id.subtitle);
                wire(this, card);
            }
        }
    }
}
